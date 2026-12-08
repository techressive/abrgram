package app.abrgram.transfer

import android.app.PendingIntent
import android.content.Intent
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.app.NotificationCompat
import androidx.work.*
import app.abrgram.AbrgramApplication
import app.abrgram.R
import app.abrgram.data.Operation
import app.abrgram.data.*
import app.abrgram.telegram.TelegramFailure
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.withLock
import android.os.SystemClock
import android.text.format.Formatter
import java.io.File

class UploadWorker(context: Context, params: WorkerParameters): CoroutineWorker(context, params) {
    private val app = applicationContext as AbrgramApplication
    private var notificationTransferId = ""
    private var notificationSession = 0L
    private var notificationName = ""
    private var notificationProgress = UploadProgress()
    private suspend fun report(transferId: String, progress: UploadProgress) {
        notificationProgress = progress
        setProgress(TransferProgressData.encode(transferId, progress))
        setForeground(getForegroundInfo())
    }
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("transfers", applicationContext.getString(R.string.transfers), NotificationManager.IMPORTANCE_LOW))
        val progress = notificationProgress
        val phaseLabel = applicationContext.getString(when(progress.phase) {
            "preparing" -> R.string.transfer_preparing
            "confirming" -> R.string.transfer_confirming
            else -> R.string.transfer_running
        })
        val details = if(progress.phase == "uploading") applicationContext.getString(R.string.transfer_notification,
            Formatter.formatShortFileSize(applicationContext, progress.uploaded),
            Formatter.formatShortFileSize(applicationContext, progress.total),
            Formatter.formatShortFileSize(applicationContext, progress.bytesPerSecond)) else phaseLabel
        val cancel = PendingIntent.getBroadcast(applicationContext, id.hashCode(),
            Intent(applicationContext, CancelUploadReceiver::class.java).apply {
                data = Uri.parse("abrgram://cancel/${notificationTransferId}")
                putExtra("transfer_id", notificationTransferId); putExtra("session", notificationSession)
            }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(applicationContext, "transfers").setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(notificationName.ifBlank { applicationContext.getString(R.string.uploading) })
            .setContentText(details).setOnlyAlertOnce(true).setOngoing(true)
            .setProgress(100, progress.percent, progress.phase == "preparing")
            .apply { if(progress.phase != "confirming" && notificationTransferId.isNotBlank()) addAction(0, applicationContext.getString(R.string.cancel), cancel) }.build()
        return ForegroundInfo(id.hashCode(), notification, if(android.os.Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)
    }
    override suspend fun doWork(): Result {
        val transferId = inputData.getString("id") ?: return Result.failure()
        try { return app.uploadGate.withTransfer(transferId) {
            app.uploadQueue.started(transferId)
            try { runTransfer(transferId) } finally { app.uploadQueue.finished(transferId) }
        } }
        finally { app.scope.launch { runCatching { app.uploadQueue.pump() } } }
    }
    private suspend fun runTransfer(transferId: String): Result = withContext(Dispatchers.IO) {
        val retryPrefs = applicationContext.getSharedPreferences("transfer-retry", Context.MODE_PRIVATE)
        if(retryPrefs.getLong(transferId, 0) > System.currentTimeMillis()) return@withContext Result.retry()
        val dao = app.database.cache()
        var row = dao.transfer(transferId) ?: return@withContext Result.failure()
        if(row.status in setOf("cancelled", "complete", "paused")) return@withContext Result.success()
        notificationTransferId = transferId; notificationSession = row.session
        suspend fun checkpoint() { if(dao.updateTransfer(row) == 0) throw CancellationException("transfer cancelled or session changed") }
        try {
            notificationName = row.name
            report(transferId, UploadProgress(total = row.size))
            check(row.session == app.repository.session())
            row = row.copy(status = "running")
            checkpoint()
            app.repository.initialize()
            check(row.session == app.repository.session())
            if(row.stagedPath.isBlank()) {
                val target = File(applicationContext.filesDir, "uploads/$transferId/${row.name}").apply { parentFile!!.mkdirs() }
                applicationContext.contentResolver.openInputStream(Uri.parse(row.uri))!!.use { input -> target.outputStream().use { out ->
                    val buffer = ByteArray(128 * 1024)
                    while(true) { ensureActive(); val count = input.read(buffer); if(count == -1) break; out.write(buffer, 0, count) }
                } }
                row = row.copy(stagedPath = target.absolutePath, size = target.length(), checksum = hashFile(target) { ensureActive() })
                checkpoint()
                val source = Uri.parse(row.uri)
                if(source.authority == "${applicationContext.packageName}.files" && source.path?.startsWith("/imports/") == true) applicationContext.contentResolver.delete(source, null, null)
            }
            if(row.messageId == 0L) {
                val latest = MutableStateFlow<UploadProgress?>(null)
                val meter = UploadMeter()
                val messageId = coroutineScope {
                    val reporter = launch {
                        while(isActive) {
                            val sample = latest.value
                            val measured = sample?.let { meter.sample(it.uploaded, it.total, SystemClock.elapsedRealtime()) } ?: UploadProgress(total = row.size)
                            report(transferId, measured.copy(phase = when {
                                sample == null -> "preparing"
                                sample.total > 0 && sample.uploaded >= sample.total -> "confirming"
                                else -> "uploading"
                            }))
                            // Persist percentage for a waiting/restarted queue without changing the Room schema.
                            dao.updateTransferProgress(row.id, row.session, measured.percent)
                            delay(1000)
                        }
                    }
                    try {
                        app.repository.uploadContent(row.stagedPath, row.id, row.session) { file ->
                            val total = row.size.takeIf { it > 0 } ?: maxOf(file.size, file.expectedSize)
                            val uploaded = if(file.remote.isUploadingCompleted) total else file.remote.uploadedSize
                            latest.value = UploadProgress(uploaded.coerceAtLeast(0), total, phase = "uploading")
                        }
                    } finally { reporter.cancelAndJoin() }
                }
                row = row.copy(messageId = messageId, progress = 100, status = "running")
                checkpoint()
            }
            // Bytes can be fully uploaded while filesystem metadata still needs acknowledgement.
            report(transferId, UploadProgress(row.size, row.size, phase = "confirming"))
            val node = Node(id = row.id, parent = row.parent, name = row.name, size = row.size, mime = row.mime, messageId = row.messageId, checksum = row.checksum)
            app.repository.commit(Operation(id = row.id, kind = "create", target = node.id, node = node), row.session)
            dao.updateTransfer(row.copy(status = "complete", progress = 100))
            File(row.stagedPath).delete()
            dao.removeDraft(row.id)
            retryPrefs.edit().remove(transferId).apply()
            Result.success()
        } catch(e: CancellationException) {
            withContext(NonCancellable) { dao.interruptTransfer(row.id, row.session) }
            throw e
        } catch(e: Exception) {
            if(e is TelegramFailure && e.code == 429) {
                retryPrefs.edit().putLong(transferId, System.currentTimeMillis() + (retryAfterSeconds(e.reason) ?: 60) * 1000).commit()
                dao.transfer(row.id)?.takeIf { it.session == row.session }?.let { dao.updateTransfer(it.copy(status = "waiting")) }
                return@withContext Result.retry()
            }
            val retryable = e !is IllegalArgumentException && (e !is TelegramFailure || e.code == 429 || e.code >= 500)
            dao.transfer(row.id)?.takeIf { it.session == row.session }?.let { dao.updateTransfer(it.copy(status = if(retryable && runAttemptCount < 8) "waiting" else "failed")) }
            if(retryable && runAttemptCount < 8) Result.retry() else Result.failure()
        }
    }
    companion object {
        private suspend fun stopWork(app: AbrgramApplication, id: String) {
            withTimeout(5_000) { WorkManager.getInstance(app).cancelUniqueWork("upload-$id").await() }
            app.uploadGate.withTransfer(id) { }
        }
        suspend fun cancel(app: AbrgramApplication, transferId: String, session: Long) = withContext(Dispatchers.IO) {
            app.queueControl.withLock { app.uploadControls.withTransfer(transferId) {
                if(app.database.cache().cancelTransfer(transferId, session) == 1) stopWork(app, transferId)
            } }
            app.uploadQueue.pump()
        }
        suspend fun pause(app: AbrgramApplication, transferId: String, session: Long) = withContext(Dispatchers.IO) {
            app.queueControl.withLock { app.uploadControls.withTransfer(transferId) {
                if(app.database.cache().pauseTransfer(transferId, session) == 1) stopWork(app, transferId)
            } }
            app.uploadQueue.pump()
        }
        suspend fun resume(app: AbrgramApplication, transferId: String, session: Long) = withContext(Dispatchers.IO) {
            app.queueControl.withLock { app.uploadControls.withTransfer(transferId) {
                val row = app.database.cache().transfer(transferId)
                if(row?.session == session && row.status == "paused") { stopWork(app, transferId); app.database.cache().resumeTransfer(transferId, session) }
            } }
            app.uploadQueue.pump()
        }
        suspend fun retry(app: AbrgramApplication, transferId: String, session: Long, wifiOnly: Boolean) = withContext(Dispatchers.IO) {
            app.queueControl.withLock { app.uploadControls.withTransfer(transferId) {
                val row = app.database.cache().transfer(transferId)
                if(row?.session == session && row.status in setOf("failed", "cancelled")) { stopWork(app, transferId); app.database.cache().retryTransfer(transferId, session) }
            } }
            app.uploadQueue.pump()
        }
        suspend fun bulk(app: AbrgramApplication, action: String, expectedSession: Long) = withContext(Dispatchers.IO) {
            app.queueControl.withLock {
                val dao = app.database.cache(); val session = expectedSession
                check(session == app.repository.session())
                val rows = dao.allTransfers().filter { it.session == session }
                when(action) {
                    "pause", "cancel" -> {
                        val eligible = rows.filter { canCancelUpload(it.status, it.progress) && (action == "cancel" || it.status != "paused") }
                        for(ids in eligible.map { it.id }.chunked(400)) dao.batchStop(session, if(action == "pause") "paused" else "cancelled", action == "cancel", ids)
                        val target = if(action == "pause") "paused" else "cancelled"
                        val changed = transitionedStopIds(eligible, dao.allTransfers(), target, session)
                        for(row in eligible.filter { it.id in changed }) stopWork(app, row.id)
                    }
                    "resume" -> for(row in rows.filter { it.status == "paused" }) { stopWork(app, row.id); dao.resumeTransfer(row.id, session) }
                    "retry" -> for(row in rows.filter { it.status == "failed" }) { stopWork(app, row.id); dao.retryTransfer(row.id, session) }
                }
            }
            app.uploadQueue.pump()
        }
        suspend fun enqueue(app: AbrgramApplication, uri: Uri, parent: String?, wifiOnly: Boolean, expectedSession: Long = app.repository.session()): String {
            val resolver = app.contentResolver
            var name = "file"
            var size = 0L
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor -> if(cursor.moveToFirst()) {
                cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { if(!cursor.isNull(it)) name = cursor.getString(it) }
                cursor.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 }?.let { if(!cursor.isNull(it)) size = cursor.getLong(it).coerceAtLeast(0) }
            } }
            name = name.substringAfterLast('/').substringAfterLast('\\').filter { it.code >= 32 }.take(255).ifBlank { "file" }
            val id = java.util.UUID.randomUUID().toString()
            app.repository.enqueueTransfer(Transfer(id, uri.toString(), parent, name, size = size, mime = resolver.getType(uri) ?: "application/octet-stream", session = expectedSession, queueOrder = System.currentTimeMillis()))
            app.uploadQueue.pump()
            return id
        }
        fun schedule(context: Context, id: String, wifiOnly: Boolean): androidx.work.Operation {
            val request = OneTimeWorkRequestBuilder<UploadWorker>().setInputData(workDataOf("id" to id))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(if(wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, java.util.concurrent.TimeUnit.SECONDS)
                .addTag("transfers").build()
            return WorkManager.getInstance(context).enqueueUniqueWork("upload-$id", ExistingWorkPolicy.KEEP, request)
        }
    }
}
