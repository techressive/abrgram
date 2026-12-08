package app.abrgram.data

import android.content.Context
import android.net.Uri
import app.abrgram.telegram.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
            dao.deleteNodes(); dao.deleteTransfers(); dao.deleteOffline()
            File(context.filesDir, "offline").deleteRecursively()
        }
        identity.edit().putLong("user", me.id).commit()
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
        return found?.id ?: telegram.document(storageChat, path, "ABRGRAM_FILE_$operationId", onUpload).id
    }
    suspend fun cachedDownload(node: Node): File {
        dao.offline(node.id)?.let { cached -> File(cached.path).takeIf { it.isFile }?.let { return it } }
        val message = telegram.request(TdApi.GetMessage(chatId, node.messageId))
        val document = (message.content as? TdApi.MessageDocument)?.document ?: error("missing file")
        val remote = telegram.request(TdApi.DownloadFile(document.document.id, 16, 0, 0, true), timeoutMillis = 30 * 60_000L)
        check(remote.local.isDownloadingCompleted) { "download incomplete" }
        val file = File(remote.local.path)
        check(node.checksum.isNotBlank() && hashFile(file) == node.checksum) { "integrity" }
        return file
    }
    suspend fun saveOffline(node: Node): File = withContext(Dispatchers.IO) {
        val source = cachedDownload(node)
        val target = File(context.filesDir, "offline/${sha256(node.id.toByteArray())}").apply { parentFile?.mkdirs() }
        if(source != target) source.inputStream().use { input -> target.outputStream().use { input.copyTo(it) } }
        dao.saveOffline(OfflineFile(node.id, target.absolutePath, System.currentTimeMillis()))
        target
    }
    suspend fun export(node: Node, uri: Uri) = withContext(Dispatchers.IO) {
        val source = cachedDownload(node)
        context.contentResolver.openOutputStream(uri, "w")!!.use { out -> source.inputStream().use { it.copyTo(out) } }
    }
    suspend fun logout() = lock.withLock {
        val identity = context.getSharedPreferences("identity", Context.MODE_PRIVATE)
        identity.edit().putLong("session", session() + 1).commit()
        telegram.request(TdApi.LogOut())
        androidx.work.WorkManager.getInstance(context).cancelAllWorkByTag("transfers")
        dao.deleteNodes(); dao.deleteTransfers(); dao.deleteOffline()
        File(context.filesDir, "offline").deleteRecursively()
        File(context.filesDir, "uploads").deleteRecursively()
        File(context.filesDir, "imports").deleteRecursively()
        File(context.cacheDir, "shared").deleteRecursively()
        chatId = 0; initializedUser = 0; historyUser = 0; historyChat = 0; latestMessageId = 0; filesystem = Filesystem(); operations = emptyList()
    }
}
fun hashFile(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input -> val buffer = ByteArray(128 * 1024); while(true) { val count = input.read(buffer); if(count == -1) break; digest.update(buffer, 0, count) } }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
