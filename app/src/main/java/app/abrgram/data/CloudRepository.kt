package app.abrgram.data

import android.content.Context
import android.net.Uri
import app.abrgram.AbrgramApplication
import app.abrgram.transfer.OfflineWorker
import androidx.work.await
import app.abrgram.telegram.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.encodeToString
import org.drinkless.tdlib.TdApi
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong

class CloudRepository(val context: Context, val telegram: TelegramClient, val dao: CacheDao) {
    companion object { const val MARKER = "Abrgram personal storage · filesystem v1"; const val TITLE = "فضای Abrgram" }
    val nodes = dao.observeNodes().map { rows -> rows.map { Wire.decodeFromString<Node>(it.json) } }
    val syncing = MutableStateFlow(false)
    val accountName = MutableStateFlow("")
    val accountPhone = MutableStateFlow("")
    val conflicts = MutableStateFlow(0)
    private val lock = Mutex()
    fun session(): Long = context.getSharedPreferences("identity", Context.MODE_PRIVATE).getLong("session", 0)
    @Volatile private var chatId: Long = 0
    private var initializedUser: Long = 0
    private var historyUser = 0L
    private var historyChat = 0L
    private val invalidations = AtomicLong()
    private var appliedInvalidation = 0L
    init { telegram.onHistoryInvalidated = { id -> if(ownsChat(id)) invalidations.incrementAndGet() } }
    private var latestMessageId: Long = 0
    private var filesystem = Filesystem()
    private var operations = emptyList<Pair<Long, Operation>>()
    fun ownsChat(id: Long) = chatId != 0L && chatId == id
    suspend fun initialize() = lock.withLock {
        telegram.awaitReady()
        val me = telegram.request(TdApi.GetMe())
        if(initializedUser == me.id && chatId != 0L) { syncLocked(); return@withLock }
        val identity = context.getSharedPreferences("identity", Context.MODE_PRIVATE)
        val old = identity.getLong("user", 0)
        if(old != 0L && old != me.id) {
            identity.edit().putLong("session", session() + 1).remove("storage_chat").remove("storage_user").commit()
            dao.deleteNodes(); dao.deleteTransfers(); dao.deleteOffline(); dao.deletePins(); dao.deleteDrafts()
            File(context.filesDir, "offline").deleteRecursively()
        }
        identity.edit().putLong("user", me.id).putBoolean("logged_in", true).commit()
        accountName.value = listOf(me.firstName, me.lastName).filter { it.isNotBlank() }.joinToString(" ")
        accountPhone.value = "+" + me.phoneNumber
        val cached = if(identity.getLong("storage_user", 0) == me.id) identity.getLong("storage_chat", 0) else 0
        chatId = if(cached != 0L && isStorage(cached)) cached else discoverStorage()
        identity.edit().putLong("storage_user", me.id).putLong("storage_chat", chatId).commit()
        if(historyUser != me.id || historyChat != chatId) {
            operations = emptyList(); latestMessageId = 0; historyUser = me.id; historyChat = chatId
        }
        syncLocked()
        // Canonical IDs make simultaneous setup on multiple devices idempotent.
        for(candidate in DefaultFolders.pending(filesystem.nodes)) {
            syncLocked()
            if(DefaultFolders.pending(filesystem.nodes).any { it.id == candidate.id }) {
                try { commitLocked(candidate) }
                catch(e: IllegalArgumentException) {
                    val name = candidate.node!!.name
                    if(filesystem.nodes.none { it.folder && it.parent == null && !it.trashed && DefaultFolders.sameName(it.name, name) }) throw e
                }
            }
        }
        initializedUser = me.id
    }
    private suspend fun isStorage(id: Long): Boolean {
        try {
            val chat = telegram.request(TdApi.GetChat(id))
            val type = chat.type as? TdApi.ChatTypeSupergroup ?: return false
            if(!type.isChannel) return false
            val group = telegram.request(TdApi.GetSupergroup(type.supergroupId))
            if(group.status !is TdApi.ChatMemberStatusCreator || group.usernames?.activeUsernames?.isNotEmpty() == true) return false
            return telegram.request(TdApi.GetSupergroupFullInfo(type.supergroupId)).description == MARKER
        } catch(e: TelegramFailure) { if(e.code == 400 || e.code == 404) return false else throw e }
    }
    private suspend fun discoverStorage(): Long {
        val ids = mutableSetOf<Long>()
        for(list in listOf(TdApi.ChatListMain(), TdApi.ChatListArchive())) {
            while(true) {
                try { telegram.request(TdApi.LoadChats(list, 200)) }
                catch(e: TelegramFailure) { if(e.code == 404) break else throw e }
            }
            ids += telegram.request(TdApi.GetChats(list, Int.MAX_VALUE)).chatIds.toList()
        }
        val matches = mutableListOf<Long>()
        for(id in ids) if(isStorage(id)) matches += id
        require(matches.size <= 1) { "multiple storage channels" }
        return matches.singleOrNull() ?: telegram.request(TdApi.CreateNewSupergroupChat().apply {
            title = TITLE; isChannel = true; description = MARKER; messageAutoDeleteTime = 0
        }).id
    }
    suspend fun enqueueTransfer(row: Transfer) = lock.withLock { check(row.session == session()); dao.saveTransfer(row) }
    suspend fun sync(force: Boolean = false) = lock.withLock { check(chatId != 0L); syncLocked(force) }
    private suspend fun syncLocked(force: Boolean = false) {
        syncing.value = true
        try {
            val generation = invalidations.get()
            val full = force || latestMessageId == 0L || generation != appliedInvalidation
            val watermark = if(full) 0L else latestMessageId
            val added = mutableListOf<Pair<Long, Operation>>()
            var from = 0L
            var newest = watermark
            while(true) {
                val page = telegram.request(TdApi.GetChatHistory(chatId, from, 0, 100, false)).messages
                if(page.isEmpty()) break
                newest = maxOf(newest, page.filter { confirmedHistoryMessage(it.id, it.sendingState != null) }.maxOfOrNull { it.id } ?: 0L)
                for(message in page) {
                    if(!confirmedHistoryMessage(message.id, message.sendingState != null) || message.id <= watermark) continue
                    val text = (message.content as? TdApi.MessageText)?.text?.text ?: continue
                    if(text.startsWith(Envelope.PREFIX)) {
                        val operation = try { Envelope.decode(text) } catch(e: Exception) { throw MetadataIntegrityException() }
                        added += message.id to operation
                    }
                }
                val oldest = page.minOf { it.id }
                if(oldest <= watermark) break
                val next = olderHistoryCursor(oldest) ?: break
                if(from != 0L && next >= from) break
                from = next
            }
            if(!full && added.isEmpty()) { latestMessageId = newest; return }
            val events = ((if(full) emptyList() else operations) + added).distinctBy { it.first }
            val (fs, rejected) = Filesystem.replay(events)
            // Publish only after a complete, validated scan. Failures retain the previous cache/cursor.
            dao.replaceNodes(fs.nodes.map { CachedNode(it.id, Wire.encodeToString(it)) })
            filesystem = fs; operations = events; latestMessageId = newest; conflicts.value = rejected; appliedInvalidation = generation
            context.contentResolver.notifyChange(Uri.parse("content://${context.packageName}.documents"), null)
            context.contentResolver.notifyChange(android.provider.DocumentsContract.buildRootsUri("${context.packageName}.documents"), null)
            if(dao.pins().isNotEmpty()) OfflineWorker.schedule(app)
        } finally { syncing.value = false }
    }
    suspend fun commit(op: Operation, expectedSession: Long = session()) = lock.withLock {
        check(expectedSession == session()) { "session changed" }
        syncLocked()
        commitLocked(op)
    }
    private suspend fun commitLocked(op: Operation) {
        if(operations.any { it.second.id == op.id }) { check(filesystem.accepted(op.id)) { "metadata conflict" }; return }
        val trial = Filesystem.replay(operations).first
        trial.apply(op)
        val text = Envelope.encode(op)
        require(text.toByteArray().size <= 3500) { "metadata too large" }
        val confirmed = telegram.text(chatId, text)
        repeat(3) { attempt ->
            syncLocked()
            if(operations.any { it.first == confirmed.id }) return@repeat
            delay(250L shl attempt)
        }
        if(operations.none { it.first == confirmed.id }) throw TelegramFailure(503, "history pending")
        check(filesystem.accepted(op.id)) { "metadata conflict" }
    }

    suspend fun uploadContent(path: String, operationId: String, expectedSession: Long, onUpload: ((TdApi.File) -> Unit)? = null): Long {
        check(expectedSession == session())
        val storageChat = chatId
        // Retry/restart finds an acknowledged document by its unique operation caption before sending again.
        val found = telegram.request(TdApi.SearchChatMessages().apply {
            chatId = storageChat; query = "ABRGRAM_FILE_$operationId"; limit = 10
            filter = TdApi.SearchMessagesFilterDocument()
        }).messages.firstOrNull { confirmedHistoryMessage(it.id, it.sendingState != null) && (it.content as? TdApi.MessageDocument)?.caption?.text == "ABRGRAM_FILE_$operationId" }
        if(found != null) return found.id
        val source = File(path)
        val thumb = File(source.parentFile, "thumbnail.jpg")
        val mime = dao.transfer(operationId)?.mime ?: "application/octet-stream"
        val dimensions = ThumbnailMaker.create(source, mime, thumb)
        currentCoroutineContext().ensureActive()
        val input = dimensions?.let { TdApi.InputThumbnail(TdApi.InputFileLocal(thumb.path), it.first, it.second) }
        return telegram.document(storageChat, path, "ABRGRAM_FILE_$operationId", onUpload, input).id
    }
    private val app get() = context.applicationContext as AbrgramApplication
    suspend fun snapshot(): List<Node> = dao.allNodes().map { Wire.decodeFromString<Node>(it.json) }
    suspend fun remoteDocument(node: Node): TdApi.Document {
        if(chatId == 0L || !telegram.ready.value) initialize()
        val message = telegram.request(TdApi.GetMessage(chatId, node.messageId))
        return (message.content as? TdApi.MessageDocument)?.document ?: error("missing file")
    }
    suspend fun acquireContent(node: Node, expectedSession: Long = session(), progress: (Long, Long, String) -> Unit = { _, _, _ -> }): CacheLease = leaseOnIO { acquireContentInternal(node, expectedSession, progress) }!!
    private suspend fun acquireContentInternal(node: Node, expectedSession: Long, progress: (Long, Long, String) -> Unit): CacheLease = withContext(Dispatchers.IO) {
        check(expectedSession == session())
        dao.offline(node.id)?.let { cached -> if(File(cached.path).isFile) return@withContext app.mediaCache.acquire(File(cached.path)) }
        val key = "file-${sha256("$expectedSession:${node.id}:${node.checksum}".toByteArray())}"
        app.mediaCache.cached(key)?.let { return@withContext it }
        app.downloadGate.withLock {
            check(expectedSession == session())
            app.mediaCache.cached(key)?.let { return@withLock it }
            val prefs = app.settings.flow.first(); app.mediaCache.limitBytes = prefs.cacheMiB * 1024L * 1024
            val document = remoteDocument(node)
            val part = app.mediaCache.beginWrite("$key.part")
            val subscription = telegram.observeFile(document.document.id) { file ->
                progress(file.local.downloadedSize, maxOf(file.size, file.expectedSize, node.size), "downloading")
            }
            try {
                val remote = telegram.request(TdApi.DownloadFile(document.document.id, 16, 0, 0, true), timeoutMillis = 30 * 60_000L)
                check(remote.local.isDownloadingCompleted) { "download incomplete" }
                progress(node.size, node.size, "verifying")
                val source = File(remote.local.path)
                val jobContext = currentCoroutineContext()
                check(node.checksum.isNotBlank() && hashFile(source) { jobContext.ensureActive() } == node.checksum) { "integrity" }
                copyFileChecked(source, part)
                currentCoroutineContext().ensureActive(); check(expectedSession == session())
                val lease = app.mediaCache.commit(part, key)
                // The protected copy/lease is now independent of TDLib's download cache.
                try { telegram.request(TdApi.DeleteFile(document.document.id), timeoutMillis = 3_000) } catch(e: CancellationException) { lease.close(); throw e } catch(_: Exception) { }
                lease
            } catch(e: CancellationException) {
                withContext(NonCancellable) { try { telegram.request(TdApi.CancelDownloadFile(document.document.id, false), timeoutMillis = 3_000) } catch(_: Exception) { } }
                throw e
            } finally { subscription.close(); part.delete(); app.mediaCache.endWrite(part) }
        }
    }
    suspend fun thumbnail(node: Node): CacheLease? = leaseOnIO { thumbnailInternal(node) }
    private suspend fun thumbnailInternal(node: Node): CacheLease? = app.thumbnailSlots.withPermit { app.thumbnailGate.withTransfer("${session()}:${node.id}") { withContext(Dispatchers.IO) {
        if(node.folder || !(node.mime.startsWith("image/") || node.mime.startsWith("video/"))) return@withContext null
        val expectedSession = session()
        val key = "thumb-${sha256("$expectedSession:${node.id}:${node.checksum}".toByteArray())}.jpg"
        app.mediaCache.cached(key)?.let { return@withContext it }
        var source: CacheLease? = null
        val target = app.mediaCache.file(key); val part = app.mediaCache.beginWrite("$key.part")
        try {
            val document = if(telegram.ready.value && telegram.connection.value) remoteDocument(node) else null
            val remoteThumb = document?.thumbnail?.file
            if(remoteThumb != null) app.downloadGate.withLock {
                try {
                    val downloaded = telegram.request(TdApi.DownloadFile(remoteThumb.id, 1, 0, 0, true), timeoutMillis = 30_000)
                    if(downloaded.local.isDownloadingCompleted) copyFileChecked(File(downloaded.local.path), part)
                } finally {
                    withContext(NonCancellable) {
                        try { telegram.request(TdApi.CancelDownloadFile(remoteThumb.id, false), timeoutMillis = 3_000); telegram.request(TdApi.DeleteFile(remoteThumb.id), timeoutMillis = 3_000) } catch(_: Exception) { }
                    }
                }
            }
            if(!part.isFile) {
                val offline = dao.offline(node.id)?.path?.let(::File)?.takeIf { it.isFile }
                source = if(offline != null) app.mediaCache.acquire(offline) else {
                    val contentKey = "file-${sha256("$expectedSession:${node.id}:${node.checksum}".toByteArray())}"
                    app.mediaCache.cached(contentKey) ?: if(node.mime.startsWith("image/") && node.size <= 8L * 1024 * 1024 && telegram.connection.value) acquireContent(node) else null
                }
                val local = source?.file ?: return@withContext null
                if(ThumbnailMaker.create(local, node.mime, part) == null) return@withContext null
            }
            currentCoroutineContext().ensureActive(); check(expectedSession == session())
            app.mediaCache.commit(part, key)
        } finally { source?.close(); part.delete(); app.mediaCache.endWrite(part) }
    } } }
    suspend fun saveOffline(node: Node, expected: Long = session()): File = withContext(Dispatchers.IO) {
        check(expected == session())
        val target = File(context.filesDir, "offline/${sha256(node.id.toByteArray())}").apply { parentFile?.mkdirs() }
        val part = File(target.path + ".part")
        try {
            acquireContent(node, expected).use { lease ->
                if(lease.file != target) copyFileChecked(lease.file, part)
                lock.withLock {
                    currentCoroutineContext().ensureActive(); check(expected == session())
                    app.mediaCache.publishPinned(part.takeIf { lease.file != target }, target)
                    dao.saveOffline(OfflineFile(node.id, target.absolutePath, System.currentTimeMillis()))
                }
            }
            app.offlineRevision.value++; target
        } finally { part.delete() }
    }
    suspend fun <T> accountWrite(expected: Long, write: suspend () -> T): T = lock.withLock { check(expected == session()); write() }
    suspend fun persistDraft(draft: ProviderDraft) = lock.withLock { check(draft.session == session()); dao.saveDraft(draft) }
    suspend fun pinOffline(node: Node, expected: Long = session()) {
        accountWrite(expected) { dao.savePin(OfflinePin(node.id, node.folder, expected)) }
        OfflineWorker.schedule(app)
    }
    suspend fun unpinOffline(id: String, expected: Long = session()) {
        accountWrite(expected) { dao.removePin(id) }
        androidx.work.WorkManager.getInstance(app).cancelAllWorkByTag("offline").await()
        OfflineWorker.ensurePeriodic(app); OfflineWorker.schedule(app)
    }
    suspend fun profilePhoto(): android.graphics.Bitmap? = withContext(Dispatchers.IO) {
        val expected = session()
        val me = telegram.request(TdApi.GetMe())
        val small = me.profilePhoto?.small ?: return@withContext null
        app.downloadGate.withLock {
            val file = telegram.request(TdApi.DownloadFile(small.id, 1, 0, 0, true), timeoutMillis = 30_000)
            if(expected != session() || !file.local.isDownloadingCompleted) return@withLock null
            android.graphics.BitmapFactory.decodeFile(file.local.path)
        }
    }
    suspend fun export(node: Node, uri: Uri, progress: (Long, Long, String) -> Unit = { _, _, _ -> }) = withContext(Dispatchers.IO) {
        val expected = session()
        progress(0, node.size, "waiting")
        acquireContent(node, expected, progress).use { lease ->
            check(expected == session())
            val total = lease.file.length()
            progress(0, total, "saving")
            context.contentResolver.openOutputStream(uri, "w")!!.use { out ->
                lease.file.inputStream().use { input ->
                    val buffer = ByteArray(64 * 1024); var copied = 0L
                    while(true) {
                        currentCoroutineContext().ensureActive(); check(expected == session())
                        val count = input.read(buffer); if(count < 0) break
                        out.write(buffer, 0, count); copied += count
                        progress(copied, total, "saving")
                    }
                }
            }
        }
    }
    suspend fun logout() = lock.withLock {
        val identity = context.getSharedPreferences("identity", Context.MODE_PRIVATE)
        identity.edit().putLong("session", session() + 1).putBoolean("logged_in", false).commit()
        telegram.request(TdApi.LogOut())
        androidx.work.WorkManager.getInstance(context).cancelAllWorkByTag("transfers")
        androidx.work.WorkManager.getInstance(context).cancelAllWorkByTag("offline")
        dao.deleteNodes(); dao.deleteTransfers(); dao.deleteOffline(); dao.deletePins(); dao.deleteDrafts()
        File(context.filesDir, "offline").deleteRecursively()
        File(context.filesDir, "uploads").deleteRecursively()
        File(context.filesDir, "imports").deleteRecursively()
        File(context.cacheDir, "shared").deleteRecursively()
        app.mediaCache.trim(clear = true)
        context.contentResolver.notifyChange(Uri.parse("content://${context.packageName}.documents"), null)
        context.contentResolver.notifyChange(android.provider.DocumentsContract.buildRootsUri("${context.packageName}.documents"), null)
        chatId = 0; initializedUser = 0; historyUser = 0; historyChat = 0; latestMessageId = 0; filesystem = Filesystem(); operations = emptyList()
    }
}
fun hashFile(file: File, checkCancelled: () -> Unit = {}): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input -> val buffer = ByteArray(128 * 1024); while(true) { checkCancelled(); val count = input.read(buffer); if(count == -1) break; digest.update(buffer, 0, count) } }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

private suspend fun copyFileChecked(source: File, target: File) {
    val ctx = currentCoroutineContext()
    source.inputStream().use { input -> target.outputStream().use { output ->
        val bytes = ByteArray(128 * 1024)
        while(true) { ctx.ensureActive(); val count = input.read(bytes); if(count < 0) break; output.write(bytes, 0, count) }
    } }
}

private suspend fun leaseOnIO(block: suspend () -> CacheLease?): CacheLease? {
    var lease: CacheLease? = null
    try { return withContext(Dispatchers.IO) { block().also { lease = it } } }
    catch(e: CancellationException) { lease?.close(); throw e }
}
