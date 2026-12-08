package app.abrgram.transfer

import androidx.work.WorkManager
import androidx.work.WorkInfo
import androidx.work.await
import app.abrgram.AbrgramApplication
import app.abrgram.data.Transfer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import com.google.common.util.concurrent.ListenableFuture

suspend fun <T> ListenableFuture<T>.awaitValue(): T = suspendCancellableCoroutine { continuation ->
    addListener({ if(continuation.isActive) try { continuation.resume(get()) } catch(e: Exception) { continuation.resumeWithException(e) } }, { it.run() })
}
fun queueCandidates(rows: List<Transfer>, active: Set<String>, slots: Int): List<Transfer> = rows.filter { it.status == "queued" && it.id !in active }.sortedBy { it.queueOrder }.take((slots.coerceIn(1,3) - active.size).coerceAtLeast(0))
class UploadQueue(private val app: AbrgramApplication) {
    private val lock = Mutex()
    private val held = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    fun started(id: String) { held += id }
    fun finished(id: String) { held -= id }
    suspend fun pump() = lock.withLock {
        val dao = app.database.cache(); val session = app.repository.session()
        for(draft in dao.drafts().filter { it.session == session && it.status == "queued" }) {
            if(dao.transfer(draft.id) == null && java.io.File(draft.path).isFile) {
                val uri = androidx.core.content.FileProvider.getUriForFile(app, "${app.packageName}.files", java.io.File(draft.path))
                app.repository.enqueueTransfer(Transfer(draft.id, uri.toString(), draft.parent, draft.name, mime = draft.mime, size = java.io.File(draft.path).length(), session = session, queueOrder = System.currentTimeMillis()))
            }
        }
        var rows = dao.allTransfers().filter { it.session == session }
        val wm = WorkManager.getInstance(app)
        val active = held.toMutableSet()
        for(row in rows.filter { it.status in setOf("scheduled", "running", "waiting") }) {
            val work = wm.getWorkInfosForUniqueWork("upload-${row.id}").awaitValue()
            if(work.any { !it.state.isFinished }) active += row.id
            else dao.recoverTransfer(row.id, session)
        }
        rows = dao.allTransfers().filter { it.session == session }
        val prefs = app.settings.flow.first()
        for(row in queueCandidates(rows, active, prefs.parallelUploads)) {
            if(dao.reserveTransfer(row.id, session) == 1) UploadWorker.schedule(app, row.id, prefs.wifiOnly).await()
        }
    }
}

fun transitionedStopIds(before: List<Transfer>, after: List<Transfer>, target: String, session: Long): Set<String> {
    val eligible = before.filter { it.session == session && canCancelUpload(it.status, it.progress) }.map { it.id }.toSet()
    return after.filter { it.session == session && it.status == target && it.id in eligible }.map { it.id }.toSet()
}
