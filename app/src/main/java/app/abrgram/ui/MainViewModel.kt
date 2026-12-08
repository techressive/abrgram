package app.abrgram.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.documentfile.provider.DocumentFile
import app.abrgram.*
import app.abrgram.data.*
import app.abrgram.telegram.TelegramFailure
import app.abrgram.transfer.UploadWorker
import app.abrgram.transfer.TransferProgressData
import app.abrgram.transfer.UploadProgress
import androidx.work.WorkManager
import androidx.work.WorkInfo
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File

@OptIn(kotlinx.coroutines.FlowPreview::class)
class MainViewModel(application: Application): AndroidViewModel(application) {
    val app = application as AbrgramApplication
    val repository = app.repository
    val auth = app.telegram.authorization
    val connected = app.telegram.connection
    val connectionStatus = app.telegram.connectionStatus
    val preferences = app.settings.flow.stateIn(viewModelScope, SharingStarted.Eagerly, Preferences())
    val nodes = repository.nodes.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val transfers = app.database.cache().observeTransfers().map { rows -> rows.filter { it.status != "cancelled" && it.status != "complete" } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val transferProgress = WorkManager.getInstance(app).getWorkInfosByTagFlow("transfers")
        .map { work -> work.filter { it.state == WorkInfo.State.RUNNING }.mapNotNull { TransferProgressData.decode(it.progress) }.toMap() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap<String, UploadProgress>())
    val offlinePins = app.database.cache().observePins().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val cacheBytes = app.mediaCache.usage
    val offline = app.database.cache().observeOffline().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val message = MutableStateFlow<Int?>(null)
    val busy = MutableStateFlow(false)
    val initialized = MutableStateFlow(false)
    init {
        viewModelScope.launch {
            combine(auth, connected) { authorization, online -> authorization == "ready" && online }.distinctUntilChanged().collectLatest { available ->
                initialized.value = false
                if(available) {
                    var attempt = 0
                    while(isActive) {
                        try { withContext(Dispatchers.IO) { repository.initialize() }; initialized.value = true; break }
                        catch(e: CancellationException) { throw e }
                        catch(e: Exception) {
                            message.value = if(e is MetadataIntegrityException) R.string.error_metadata else R.string.error_generic
                            if(e !is TelegramFailure || (e.code != 429 && e.code < 500 && e.code != 408)) break
                            val seconds = retryAfterSeconds(e.reason) ?: minOf(30, 2 shl attempt.coerceAtMost(4)).toLong()
                            delay(seconds * 1000); attempt++
                        }
                    }
                }
            }
        }
        viewModelScope.launch {
            app.telegram.changed.filter { repository.ownsChat(it) }.debounce(1000).collectLatest {
                if(initialized.value && connected.value) runCatching { repository.sync() }
            }
        }
        viewModelScope.launch {
            while(isActive) { delay(30_000); if(initialized.value && connected.value) runCatching { repository.sync() } }
        }
    }
    fun perform(block: suspend () -> Unit) { val generation = repository.session(); viewModelScope.launch {
        busy.value = true
        try { withContext(Dispatchers.IO) { check(generation == repository.session()); block() } }
        catch(e: CancellationException) { throw e }
        catch(e: Exception) { message.value = when {
            e is MetadataIntegrityException -> R.string.error_metadata
            e is TelegramFailure && e.reason.contains("PHONE_NUMBER_INVALID") -> R.string.error_phone
            e is TelegramFailure && e.reason.contains("PHONE_CODE_INVALID") -> R.string.error_code
            e is TelegramFailure && e.reason.contains("PHONE_CODE_EXPIRED") -> R.string.error_code_expired
            e is TelegramFailure && e.reason.contains("PASSWORD_HASH_INVALID") -> R.string.error_password
            e is TelegramFailure && e.code == 429 -> R.string.error_rate
            e is IllegalArgumentException && e.message == "phone" -> R.string.error_phone
            e is IllegalArgumentException -> R.string.error_duplicate
            else -> R.string.error_generic
        } }
        finally { busy.value = false }
    } }
    fun login(input: String) = perform { app.telegram.authenticate(input) }
    fun refresh() = perform { app.telegram.reconnect(); if(initialized.value) repository.sync(force = true) else { repository.initialize(); initialized.value = true } }
    fun createFolder(name: String, parent: String?, generation: Long = repository.session()) = perform {
        val node = Node(name = name.trim(), parent = parent, folder = true)
        repository.commit(Operation(kind = "create", target = node.id, node = node), generation)
    }
    fun rename(node: Node, name: String, generation: Long = repository.session()) = perform { repository.commit(Operation(kind = "rename", target = node.id, text = name.trim()), generation) }
    fun favorite(node: Node, generation: Long = repository.session()) = perform { repository.commit(Operation(kind = "favorite", target = node.id, flag = !node.favorite), generation) }
    fun trash(items: List<Node>, generation: Long = repository.session()) = perform { items.forEach { repository.commit(Operation(kind = "trash", target = it.id), generation) }; message.value = R.string.trashed }
    fun restore(node: Node, generation: Long = repository.session()) = perform {
        val parent = nodes.value.firstOrNull { it.id == node.parent }?.takeUnless { hidden(it, nodes.value) }?.id
        repository.commit(Operation(kind = "restore", target = node.id, parent = parent), generation)
    }
    fun move(items: List<Node>, parent: String?, copy: Boolean, generation: Long = repository.session()) = perform {
        val source = nodes.value
        suspend fun copyNode(node: Node, destination: String?) {
            val clone = node.copy(id = java.util.UUID.randomUUID().toString(), parent = destination, favorite = false, modified = System.currentTimeMillis())
            repository.commit(Operation(kind = "create", target = clone.id, node = clone), generation)
            if(node.folder) source.filter { it.parent == node.id && !hidden(it, source) }.forEach { copyNode(it, clone.id) }
        }
        items.forEach { item ->
            // Copying into descendants is rejected before recursion, same as moving.
            var cursor = parent
            while(cursor != null) { require(cursor != item.id); cursor = source.firstOrNull { it.id == cursor }?.parent }
            if(copy) copyNode(item, parent) else repository.commit(Operation(kind = "move", target = item.id, parent = parent), generation)
        }
    }
    fun upload(uris: List<Uri>, parent: String?, generation: Long = repository.session()) = perform {
        uris.forEach { uri ->
            try { app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: SecurityException) { }
            UploadWorker.enqueue(app, uri, parent, preferences.value.wifiOnly, generation)
        }
        message.value = R.string.upload_queued
    }
    fun uploadFolder(uri: Uri, parent: String?, generation: Long = repository.session()) = perform {
        app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val tree = requireNotNull(DocumentFile.fromTreeUri(app, uri))
        suspend fun visit(directory: DocumentFile, parentId: String?) {
            val node = Node(name = directory.name ?: app.getString(R.string.folder), folder = true, parent = parentId)
            repository.commit(Operation(kind = "create", target = node.id, node = node), generation)
            directory.listFiles().forEach { if(it.isDirectory) visit(it, node.id) else UploadWorker.enqueue(app, it.uri, node.id, preferences.value.wifiOnly, generation) }
        }
        visit(tree, parent)
        message.value = R.string.upload_queued
    }
    fun saveOffline(node: Node, expected: Long = repository.session()) = perform { repository.pinOffline(node, expected); message.value = R.string.offline_queued }
    fun removeOffline(node: Node, expected: Long = repository.session()) = perform { repository.unpinOffline(node.id, expected) }
    val downloads = MutableStateFlow<Map<String, DownloadStatus>>(emptyMap())
    val accountPhoto = MutableStateFlow<android.graphics.Bitmap?>(null)
    fun loadAccountPhoto() { val expected = repository.session(); viewModelScope.launch {
        accountPhoto.value = null
        try { val photo = repository.profilePhoto(); if(expected == repository.session()) accountPhoto.value = photo }
        catch(e: CancellationException) { throw e } catch(_: Exception) { }
    } }
    fun download(node: Node, destination: Uri) {
        val id = java.util.UUID.randomUUID().toString()
        perform {
            downloads.update { it + (id to DownloadStatus(node.name, 0, node.size, "waiting")) }
            try {
                repository.export(node, destination) { done, total, phase -> downloads.update { it + (id to DownloadStatus(node.name, done, total, phase)) } }
                message.value = R.string.saved
            } finally { downloads.update { it - id } }
        }
    }
    suspend fun preview(node: Node): CacheLease = repository.acquireContent(node)
    fun retry(transfer: Transfer) = perform { UploadWorker.retry(app, transfer.id, transfer.session, preferences.value.wifiOnly) }
    fun cancelUpload(transfer: Transfer) = perform { UploadWorker.cancel(app, transfer.id, transfer.session) }
    fun pauseUpload(transfer: Transfer) = perform { UploadWorker.pause(app, transfer.id, transfer.session) }
    fun resumeUpload(transfer: Transfer) = perform { UploadWorker.resume(app, transfer.id, transfer.session) }
    fun moveUpload(transfer: Transfer, direction: Int) = perform { app.database.cache().moveQueued(transfer.id, direction); app.uploadQueue.pump() }
    fun queueAction(action: String, expected: Long = repository.session()) = perform { UploadWorker.bulk(app, action, expected) }
    fun setParallel(count: Int) = perform { app.settings.number("parallel", count.coerceIn(1,3)); app.uploadQueue.pump() }
    fun setCacheLimit(mib: Int) = perform { app.settings.number("cache_mib", mib.coerceIn(64,2048)); app.mediaCache.limitBytes = mib * 1024L * 1024; app.mediaCache.trim() }
    fun setTheme(value: String) = perform { app.settings.text("theme", value) }
    fun setFlag(key: String, value: Boolean) = perform { app.settings.flag(key, value) }
    fun sort(value: String) = perform { app.settings.text("sort", value) }
    fun logout() = perform { accountPhoto.value = null; repository.logout() }
    fun clearCache() = perform { app.mediaCache.trim(clear = true); message.value = R.string.clear_cache_done }
}
fun hidden(node: Node, all: List<Node>): Boolean {
    val index = all.associateBy { it.id }; val seen = mutableSetOf<String>(); var current: Node? = node
    while(current != null) { if(!seen.add(current.id) || current.trashed) return true; current = index[current.parent] }
    return false
}
fun category(node: Node): Int = when {
    node.mime.startsWith("image/") -> R.string.images
    node.mime.startsWith("video/") -> R.string.videos
    node.mime.startsWith("audio/") -> R.string.music
    node.mime.contains("zip") || node.mime.contains("compressed") || node.name.substringAfterLast('.').lowercase() in listOf("rar", "7z", "tar", "gz") -> R.string.archives
    node.mime.startsWith("text/") || node.mime.contains("pdf") || node.mime.contains("document") || node.mime.contains("sheet") || node.mime.contains("presentation") -> R.string.documents
    else -> R.string.other
}

data class DownloadStatus(val name: String, val done: Long, val total: Long, val phase: String)
