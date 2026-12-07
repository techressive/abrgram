package app.abrgram.transfer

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
import java.io.File

class UploadWorker(context: Context, params: WorkerParameters): CoroutineWorker(context, params) {
    private val app = applicationContext as AbrgramApplication
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("transfers", applicationContext.getString(R.string.transfers), NotificationManager.IMPORTANCE_LOW))
        val notification = NotificationCompat.Builder(applicationContext, "transfers").setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(applicationContext.getString(R.string.uploading)).setOngoing(true)
            .addAction(0, applicationContext.getString(R.string.cancel), WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)).build()
        return ForegroundInfo(id.hashCode(), notification, if(android.os.Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)
    }
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val transferId = inputData.getString("id") ?: return@withContext Result.failure()
        val retryPrefs = applicationContext.getSharedPreferences("transfer-retry", Context.MODE_PRIVATE)
        if(retryPrefs.getLong(transferId, 0) > System.currentTimeMillis()) return@withContext Result.retry()
        val dao = app.database.cache()
        var row = dao.transfer(transferId) ?: return@withContext Result.failure()
        try {
            setForeground(getForegroundInfo())
            check(row.session == app.repository.session())
            dao.updateTransfer(row.copy(status = "running"))
            app.repository.initialize()
            check(row.session == app.repository.session())
            if(row.stagedPath.isBlank()) {
                val target = File(applicationContext.filesDir, "uploads/$transferId/${row.name}").apply { parentFile!!.mkdirs() }
                applicationContext.contentResolver.openInputStream(Uri.parse(row.uri))!!.use { input -> target.outputStream().use { out ->
                    val buffer = ByteArray(128 * 1024)
                    while(true) { ensureActive(); val count = input.read(buffer); if(count == -1) break; out.write(buffer, 0, count) }
                } }
                row = row.copy(stagedPath = target.absolutePath, size = target.length(), checksum = hashFile(target))
                check(dao.updateTransfer(row) == 1)
                val source = Uri.parse(row.uri)
                if(source.authority == "${applicationContext.packageName}.files" && source.path?.startsWith("/imports/") == true) applicationContext.contentResolver.delete(source, null, null)
            }
            if(row.messageId == 0L) {
                row = row.copy(messageId = app.repository.uploadContent(row.stagedPath, row.id, row.session), progress = 90, status = "running")
                dao.updateTransfer(row)
            }
            val node = Node(id = row.id, parent = row.parent, name = row.name, size = row.size, mime = row.mime, messageId = row.messageId, checksum = row.checksum)
            app.repository.commit(Operation(id = row.id, kind = "create", target = node.id, node = node), row.session)
            dao.updateTransfer(row.copy(status = "complete", progress = 100))
            File(row.stagedPath).delete()
            retryPrefs.edit().remove(transferId).apply()
            Result.success()
        } catch(e: CancellationException) {
            withContext(NonCancellable) { if(dao.transfer(row.id)?.session == row.session) dao.updateTransfer(row.copy(status = "cancelled")) }
            throw e
        } catch(e: Exception) {
            if(e is TelegramFailure && e.code == 429) {
                retryPrefs.edit().putLong(transferId, System.currentTimeMillis() + (retryAfterSeconds(e.reason) ?: 60) * 1000).commit()
                if(dao.transfer(row.id)?.session == row.session) dao.updateTransfer(row.copy(status = "waiting"))
                return@withContext Result.retry()
            }
            val retryable = e !is IllegalArgumentException && (e !is TelegramFailure || e.code == 429 || e.code >= 500)
            if(dao.transfer(row.id)?.session == row.session) dao.updateTransfer(row.copy(status = if(retryable && runAttemptCount < 8) "waiting" else "failed"))
            if(retryable && runAttemptCount < 8) Result.retry() else Result.failure()
        }
    }
    companion object {
        suspend fun enqueue(app: AbrgramApplication, uri: Uri, parent: String?, wifiOnly: Boolean, expectedSession: Long = app.repository.session()): String {
            val resolver = app.contentResolver
            var name = "file"
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor -> if(cursor.moveToFirst()) name = cursor.getString(0) }
            name = name.substringAfterLast('/').substringAfterLast('\\').filter { it.code >= 32 }.take(255).ifBlank { "file" }
            val id = java.util.UUID.randomUUID().toString()
            app.repository.enqueueTransfer(Transfer(id, uri.toString(), parent, name, mime = resolver.getType(uri) ?: "application/octet-stream", session = expectedSession))
            schedule(app, id, wifiOnly)
            return id
        }
        fun schedule(context: Context, id: String, wifiOnly: Boolean) {
            val request = OneTimeWorkRequestBuilder<UploadWorker>().setInputData(workDataOf("id" to id))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(if(wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, java.util.concurrent.TimeUnit.SECONDS)
                .addTag("transfers").build()
            WorkManager.getInstance(context).enqueueUniqueWork("upload-$id", ExistingWorkPolicy.KEEP, request)
        }
    }
}
