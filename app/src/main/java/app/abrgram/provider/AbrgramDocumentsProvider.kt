package app.abrgram.provider

import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.*
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import android.system.ErrnoException
import android.system.OsConstants
import androidx.core.content.FileProvider
import app.abrgram.AbrgramApplication
import app.abrgram.data.*
import app.abrgram.transfer.UploadWorker
import app.abrgram.R
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileNotFoundException
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class AbrgramDocumentsProvider: DocumentsProvider() {
    private val app get() = requireNotNull(context).applicationContext as AbrgramApplication
    private val dao get() = app.database.cache()
    private val authority get() = "${app.packageName}.documents"
    private val createLock = Mutex()
    private val writers = DraftWrites()
    private fun session() = app.repository.session()
    private fun signedIn() = app.getSharedPreferences("identity", 0).let { it.getBoolean("logged_in", it.getLong("user", 0) != 0L) }
    private fun decode(id: String): String { if(!signedIn()) throw FileNotFoundException("sign in to Abrgram"); return DocumentId.parse(id, session()).key }
    private fun id(key: String) = DocumentId(session(), key).toString()
    private fun <T> io(block: suspend () -> T): T = try { runBlocking(Dispatchers.IO) { block() } } catch(e: Exception) { throw FileNotFoundException(e.message ?: "Abrgram unavailable").apply { initCause(e) } }
    private fun snapshot() = io { app.repository.snapshot() }
    private fun cursor(projection: Array<out String>?, defaults: Array<String>) = MatrixCursor(projection ?: defaults).apply { setNotificationUri(app.contentResolver, Uri.parse("content://$authority")) }
    private fun notifyChanged() { app.contentResolver.notifyChange(Uri.parse("content://$authority"), null) }
    override fun onCreate() = true
    override fun queryRoots(projection: Array<out String>?): Cursor = cursor(projection, ROOT_COLUMNS).apply {
        if(signedIn()) {
            val row = newRow(); row.add(Root.COLUMN_ROOT_ID, "abrgram"); row.add(Root.COLUMN_DOCUMENT_ID, id("root"))
            row.add(Root.COLUMN_TITLE, app.getString(R.string.app_name)); row.add(Root.COLUMN_SUMMARY, app.getString(R.string.picker_summary))
            row.add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_CREATE or Root.FLAG_SUPPORTS_RECENTS or Root.FLAG_SUPPORTS_SEARCH or Root.FLAG_SUPPORTS_IS_CHILD)
            row.add(Root.COLUMN_ICON, R.drawable.ic_launcher); row.add(Root.COLUMN_MIME_TYPES, "*/*")
        }
    }
    private fun MatrixCursor.include(node: Node) {
        val row = newRow(); row.add(Document.COLUMN_DOCUMENT_ID, id(node.id)); row.add(Document.COLUMN_DISPLAY_NAME, node.name)
        row.add(Document.COLUMN_MIME_TYPE, if(node.folder) Document.MIME_TYPE_DIR else node.mime)
        row.add(Document.COLUMN_SIZE, if(node.folder) null else node.size); row.add(Document.COLUMN_LAST_MODIFIED, node.modified)
        row.add(Document.COLUMN_FLAGS, if(node.folder) Document.FLAG_DIR_SUPPORTS_CREATE else 0)
        row.add(Document.COLUMN_ICON, if(node.folder) android.R.drawable.ic_menu_agenda else R.drawable.ic_launcher)
    }
    private fun MatrixCursor.include(draft: ProviderDraft) {
        val row = newRow(); row.add(Document.COLUMN_DOCUMENT_ID, id(draft.id)); row.add(Document.COLUMN_DISPLAY_NAME, draft.name)
        row.add(Document.COLUMN_MIME_TYPE, draft.mime); row.add(Document.COLUMN_SIZE, File(draft.path).length())
        row.add(Document.COLUMN_FLAGS, if(draft.status == "draft") Document.FLAG_SUPPORTS_WRITE or Document.FLAG_SUPPORTS_DELETE else 0)
    }
    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val key = decode(documentId); val expected = documentId.substringBefore(':').toLong()
        return cursor(projection, DOCUMENT_COLUMNS).apply {
            if(key == "root") include(Node(id = "root", name = app.getString(R.string.app_name), folder = true))
            else {
                val nodes = snapshot(); val node = nodes.firstOrNull { it.id == key && !hiddenNode(it, nodes) }
                if(node != null) include(node) else {
                    val draft = io { dao.draft(key) }?.takeIf { it.session == session() } ?: throw FileNotFoundException()
                    if(draft.parent != null && nodes.none { it.id == draft.parent && it.folder && !hiddenNode(it, nodes) }) throw FileNotFoundException()
                    include(draft)
                }
            }
            if(expected != session()) throw FileNotFoundException("account changed")
        }
    }
    override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?): Cursor {
        val key = decode(parentDocumentId); val expected = parentDocumentId.substringBefore(':').toLong(); val parent = key.takeUnless { it == "root" }; val nodes = snapshot()
        if(parent != null && nodes.none { it.id == parent && it.folder && !hiddenNode(it, nodes) }) throw FileNotFoundException()
        return cursor(projection, DOCUMENT_COLUMNS).apply {
            nodes.filter { it.parent == parent && !hiddenNode(it, nodes) }.sortedWith(compareBy<Node> { !it.folder }.thenBy { normalized(it.name) }).forEach { include(it) }
            io { dao.drafts() }.filter { it.session == session() && it.parent == parent && nodes.none { node -> node.id == it.id } }.forEach { include(it) }
            if(expected != session()) throw FileNotFoundException("account changed")
        }
    }
    override fun queryRecentDocuments(rootId: String, projection: Array<out String>?): Cursor {
        if(rootId != "abrgram" || !signedIn()) throw FileNotFoundException()
        val nodes = snapshot()
        return cursor(projection, DOCUMENT_COLUMNS).apply { nodes.filter { !it.folder && !hiddenNode(it, nodes) }.sortedByDescending { it.modified }.take(32).forEach { include(it) } }
    }
    override fun querySearchDocuments(rootId: String, query: String, projection: Array<out String>?): Cursor {
        if(rootId != "abrgram" || !signedIn()) throw FileNotFoundException()
        val nodes = snapshot()
        return cursor(projection, DOCUMENT_COLUMNS).apply { nodes.filter { !hiddenNode(it, nodes) && normalized(it.name).contains(normalized(query)) }.take(100).forEach { include(it) } }
    }
    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean {
        val parent = decode(parentDocumentId); val child = decode(documentId)
        if(parent == child || child == "root") return false
        val nodes = snapshot(); val node = nodes.firstOrNull { it.id == child }
        val draft = if(node == null) io { dao.draft(child) }?.takeIf { it.session == session() } else null
        if(node == null && draft == null || node != null && hiddenNode(node, nodes)) return false
        if(draft?.parent != null && nodes.none { it.id == draft.parent && !hiddenNode(it, nodes) }) return false
        if(parent == "root") return true
        var cursor = node?.parent ?: draft?.parent; val seen = mutableSetOf<String>()
        while(cursor != null && seen.add(cursor)) { if(cursor == parent) return true; cursor = nodes.firstOrNull { it.id == cursor }?.parent }
        return false
    }
    override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String = io { createLock.withLock {
        val key = decode(parentDocumentId); val expected = parentDocumentId.substringBefore(':').toLong(); val parent = key.takeUnless { it == "root" }; val nodes = app.repository.snapshot()
        if(parent != null && nodes.none { it.id == parent && it.folder && !hiddenNode(it, nodes) }) throw FileNotFoundException()
        val names = nodes.filter { it.parent == parent && !it.trashed }.map { it.name } + dao.drafts().filter { it.parent == parent && it.session == session() }.map { it.name }
        val name = uniqueDocumentName(displayName, names)
        val expectedSession = parentDocumentId.substringBefore(':').toLong(); val uuid = UUID.randomUUID().toString()
        if(mimeType == Document.MIME_TYPE_DIR) {
            withTimeout(30_000) { app.repository.initialize(); check(expectedSession == session()); app.repository.commit(Operation(kind = "create", target = uuid, node = Node(id = uuid, parent = parent, name = name, folder = true)), expectedSession) }
        } else {
            val file = File(app.filesDir, "imports/$uuid/$name").apply { parentFile!!.mkdirs(); createNewFile() }
            app.repository.persistDraft(ProviderDraft(uuid, parent, name, mimeType.ifBlank { "application/octet-stream" }, file.path, expectedSession))
        }
        check(expectedSession == session()); notifyChanged(); id(uuid)
    } }
    override fun deleteDocument(documentId: String) = io {
        val key = decode(documentId)
        val claim = writers.claim(key) { true } ?: throw FileNotFoundException("document is being written")
        try {
            app.repository.accountWrite(documentId.substringBefore(':').toLong()) {
                val draft = dao.draft(key)?.takeIf { it.session == session() && it.status == "draft" } ?: throw FileNotFoundException()
                File(draft.path).delete(); dao.removeDraft(key)
            }
            notifyChanged()
        } finally { claim.close() }
    }
    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        signal?.throwIfCanceled(); val key = decode(documentId); if(key == "root") throw FileNotFoundException()
        val expectedSession = documentId.substringBefore(':').toLong(); val nodes = snapshot(); val node = nodes.firstOrNull { it.id == key && !hiddenNode(it, nodes) }
        val draft = if(node == null) io { dao.draft(key) }?.takeIf { it.session == expectedSession } else null
        if(draft?.parent != null && nodes.none { it.id == draft.parent && it.folder && !hiddenNode(it, nodes) }) throw FileNotFoundException()
        if(mode != "r") {
            if(draft == null || draft.status != "draft") throw FileNotFoundException("Use Save As for an existing cloud file")
            val claim = writers.claim(key) {
                val fresh = io { dao.draft(key) }
                fresh?.session == expectedSession && fresh.status == "draft"
            } ?: throw FileNotFoundException("save is already queued or open")
            try {
                return ParcelFileDescriptor.open(File(draft.path), ParcelFileDescriptor.parseMode(mode), Handler(Looper.getMainLooper())) { error ->
                    app.scope.launch(Dispatchers.IO) {
                        try {
                            if(error == null && expectedSession == session()) {
                                app.repository.persistDraft(draft.copy(status = "queued")); app.uploadQueue.pump(); notifyChanged()
                            }
                        } catch(_: Exception) { /* Durable draft remains for recovery; never publish another session. */ }
                        finally { claim.close() }
                    }
                }
            } catch(e: Exception) { claim.close(); throw FileNotFoundException(e.message) }
        }
        if(node == null && draft == null || node?.folder == true) throw FileNotFoundException()
        if(draft?.parent != null && nodes.none { it.id == draft.parent && it.folder && !hiddenNode(it, nodes) }) throw FileNotFoundException()
        val thread = HandlerThread("Abrgram document reader").apply { start() }
        val job = SupervisorJob(app.scope.coroutineContext[Job]); var lease: CacheLease? = null; var input: RandomAccessFile? = null
        signal?.setOnCancelListener { job.cancel() }
        val callback = object: ProxyFileDescriptorCallback() {
            override fun onGetSize(): Long = node?.size ?: File(requireNotNull(draft).path).length()
            override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
                try {
                    check(expectedSession == session()); signal?.throwIfCanceled()
                    if(input == null) {
                        lease = runBlocking(job + Dispatchers.IO) {
                            if(node != null) app.repository.acquireContent(node, expectedSession)
                            else {
                                val source = File(requireNotNull(draft).path).takeIf { it.isFile } ?: dao.transfer(key)?.stagedPath?.let(::File)?.takeIf { it.isFile } ?: throw FileNotFoundException()
                                app.mediaCache.acquire(source)
                            }
                        }
                        input = RandomAccessFile(lease!!.file, "r")
                    }
                    input!!.seek(offset); return input!!.read(data, 0, size).coerceAtLeast(0)
                } catch(_: Exception) { throw ErrnoException("Abrgram read", OsConstants.EIO) }
            }
            override fun onRelease() { job.cancel(); input?.close(); lease?.close(); thread.quitSafely() }
        }
        return try { app.getSystemService(StorageManager::class.java).openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, callback, Handler(thread.looper)) }
        catch(e: Exception) { job.cancel(); thread.quitSafely(); throw FileNotFoundException(e.message) }
    }
    companion object {
        private val ROOT_COLUMNS = arrayOf(Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE, Root.COLUMN_SUMMARY, Root.COLUMN_FLAGS, Root.COLUMN_ICON, Root.COLUMN_MIME_TYPES)
        private val DOCUMENT_COLUMNS = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_FLAGS, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_ICON)
    }
}
