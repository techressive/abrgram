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

open class CloudRepository(val context: Context, private val transport: TelegramClient?, val dao: CacheDao) {
    private val telegram get() = requireNotNull(transport) { "No Telegram transport in this runtime" }
    companion object { const val MARKER = "Abrgram personal storage · filesystem v1"; const val TITLE = "فضای ابرگرام" }
    val nodes = dao.observeNodes().map { rows -> rows.map { Wire.decodeFromString<Node>(it.json) } }
    val syncing = MutableStateFlow(false)
    val accountName = MutableStateFlow("")
    val accountPhone = MutableStateFlow("")
    val conflicts = MutableStateFlow(0)
    private val lock = Mutex()
    fun session(): Long = context.getSharedPreferences("identity", Context.MODE_PRIVATE).getLong("session", 0)
    private var chatId: Long = 0
    private var filesystem = Filesystem()
    private var operations = emptyList<Pair<Long, Operation>>()
    open suspend fun importLocal(uri: Uri, parent: String?) { error("Use the persistent upload queue") }
    open suspend fun initialize() = lock.withLock {
        telegram.awaitReady()
        val me = telegram.request(TdApi.GetMe())
        val identity = context.getSharedPreferences("identity", Context.MODE_PRIVATE)
        val old = identity.getLong("user", 0)
        if(old != 0L && old != me.id) {
            identity.edit().putLong("session", session() + 1).commit()
            dao.deleteNodes(); dao.deleteTransfers(); dao.deleteOffline()
            File(context.filesDir, "offline").deleteRecursively()
        }
        identity.edit().putLong("user", me.id).commit()
        accountName.value = listOf(me.firstName, me.lastName).filter { it.isNotBlank() }.joinToString(" ")
        accountPhone.value = "+" + me.phoneNumber
        // Inspect only owned private channels, in both lists, by a stable marker; titles may change.
        val ids = mutableSetOf<Long>()
        for(list in listOf(TdApi.ChatListMain(), TdApi.ChatListArchive())) {
            while(true) {
                try { telegram.request(TdApi.LoadChats(list, 200)) }
                catch(e: TelegramFailure) { if(e.code == 404) break else throw e }
            }
            ids += telegram.request(TdApi.GetChats(list, Int.MAX_VALUE)).chatIds.toList()
        }
        val matches = mutableListOf<Long>()
        for(id in ids) {
            val chat = telegram.request(TdApi.GetChat(id))
            val type = chat.type as? TdApi.ChatTypeSupergroup ?: continue
            if(!type.isChannel) continue
            val group = telegram.request(TdApi.GetSupergroup(type.supergroupId))
            if(group.status !is TdApi.ChatMemberStatusCreator || group.usernames?.activeUsernames?.isNotEmpty() == true) continue
            val info = telegram.request(TdApi.GetSupergroupFullInfo(type.supergroupId))
            if(info.description == MARKER) matches += id
        }
        require(matches.size <= 1) { "multiple storage channels" }
        chatId = matches.singleOrNull() ?: telegram.request(TdApi.CreateNewSupergroupChat().apply {
            title = TITLE; isChannel = true; description = MARKER; messageAutoDeleteTime = 0
        }).id
        syncLocked()
    }
    open suspend fun enqueueTransfer(row: Transfer) = lock.withLock { check(row.session == session()); dao.saveTransfer(row) }
    open suspend fun sync() = lock.withLock { check(chatId != 0L); syncLocked() }
    private suspend fun syncLocked() {
        syncing.value = true
        try {
            val events = mutableListOf<Pair<Long, Operation>>()
            var from = 0L
            val visited = mutableSetOf<Long>()
            while(true) {
                val page = telegram.request(TdApi.GetChatHistory(chatId, from, 0, 100, false)).messages
                if(page.isEmpty()) break
                for(message in page) {
                    if(!visited.add(message.id)) continue
                    val text = (message.content as? TdApi.MessageText)?.text?.text ?: continue
                    if(text.startsWith(Envelope.PREFIX)) events += message.id to Envelope.decode(text)
                }
                val next = page.last().id
                if(next == from) break
                from = next
            }
            val (fs, rejected) = Filesystem.replay(events)
            filesystem = fs; operations = events; conflicts.value = rejected
            dao.replaceNodes(fs.nodes.map { CachedNode(it.id, Wire.encodeToString(it)) })
        } finally { syncing.value = false }
    }
    open suspend fun commit(op: Operation, expectedSession: Long = session()) = lock.withLock {
        check(expectedSession == session()) { "session changed" }
        syncLocked()
        if(operations.any { it.second.id == op.id }) { check(filesystem.accepted(op.id)) { "metadata conflict" }; return@withLock }
        val trial = Filesystem.replay(operations).first
        trial.apply(op)
        val text = Envelope.encode(op)
        require(text.toByteArray().size <= 3500) { "metadata too large" }
        val confirmed = telegram.text(chatId, text)
        // Re-fetch server order: another device may have committed between validation and acknowledgement.
        syncLocked()
        check(filesystem.accepted(op.id)) { "metadata conflict" }
    }

    open suspend fun uploadContent(path: String, operationId: String, expectedSession: Long): Long {
        check(expectedSession == session())
        val storageChat = chatId
        // Retry/restart finds an acknowledged document by its unique operation caption before sending again.
        val found = telegram.request(TdApi.SearchChatMessages().apply {
            chatId = storageChat; query = "ABRGRAM_FILE_$operationId"; limit = 10
            filter = TdApi.SearchMessagesFilterDocument()
        }).messages.firstOrNull { (it.content as? TdApi.MessageDocument)?.caption?.text == "ABRGRAM_FILE_$operationId" }
        return found?.id ?: telegram.document(storageChat, path, "ABRGRAM_FILE_$operationId").id
    }
    open suspend fun cachedDownload(node: Node): File {
        dao.offline(node.id)?.let { cached -> File(cached.path).takeIf { it.isFile }?.let { return it } }
        val message = telegram.request(TdApi.GetMessage(chatId, node.messageId))
        val document = (message.content as? TdApi.MessageDocument)?.document ?: error("missing file")
        val remote = telegram.request(TdApi.DownloadFile(document.document.id, 16, 0, 0, true))
        check(remote.local.isDownloadingCompleted) { "download incomplete" }
        val file = File(remote.local.path)
        check(node.checksum.isNotBlank() && hashFile(file) == node.checksum) { "integrity" }
        return file
    }
    open suspend fun saveOffline(node: Node): File = withContext(Dispatchers.IO) {
        val source = cachedDownload(node)
        val target = File(context.filesDir, "offline/${sha256(node.id.toByteArray())}").apply { parentFile?.mkdirs() }
        if(source != target) source.inputStream().use { input -> target.outputStream().use { input.copyTo(it) } }
        dao.saveOffline(OfflineFile(node.id, target.absolutePath, System.currentTimeMillis()))
        target
    }
    open suspend fun export(node: Node, uri: Uri) = withContext(Dispatchers.IO) {
        val source = cachedDownload(node)
        context.contentResolver.openOutputStream(uri, "w")!!.use { out -> source.inputStream().use { it.copyTo(out) } }
    }
    open suspend fun logout() = lock.withLock {
        val identity = context.getSharedPreferences("identity", Context.MODE_PRIVATE)
        identity.edit().putLong("session", session() + 1).commit()
        telegram.request(TdApi.LogOut())
        androidx.work.WorkManager.getInstance(context).cancelAllWorkByTag("transfers")
        dao.deleteNodes(); dao.deleteTransfers(); dao.deleteOffline()
        File(context.filesDir, "offline").deleteRecursively()
        File(context.filesDir, "uploads").deleteRecursively()
        File(context.filesDir, "imports").deleteRecursively()
        File(context.cacheDir, "shared").deleteRecursively()
        chatId = 0; filesystem = Filesystem(); operations = emptyList()
    }
}
fun hashFile(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input -> val buffer = ByteArray(128 * 1024); while(true) { val count = input.read(buffer); if(count == -1) break; digest.update(buffer, 0, count) } }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
