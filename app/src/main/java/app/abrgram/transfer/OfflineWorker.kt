package app.abrgram.transfer

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.work.*
import app.abrgram.AbrgramApplication
import app.abrgram.data.*
import app.abrgram.R
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.TimeUnit

class OfflineWorker(context: Context, params: WorkerParameters): CoroutineWorker(context, params) {
    private val app = applicationContext as AbrgramApplication
    override suspend fun getForegroundInfo(): ForegroundInfo {
        applicationContext.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("offline", applicationContext.getString(R.string.offline), NotificationManager.IMPORTANCE_LOW))
        val notification = NotificationCompat.Builder(applicationContext, "offline").setSmallIcon(R.drawable.ic_launcher).setContentTitle(applicationContext.getString(R.string.offline_sync)).setOngoing(true).setOnlyAlertOnce(true).build()
        return ForegroundInfo(id.hashCode(), notification, if(android.os.Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)
    }
    override suspend fun doWork(): Result = app.offlineGate.withLock {
        withContext(Dispatchers.IO) {
            val dao = app.database.cache(); val session = app.repository.session()
            if(dao.pins().isEmpty()) { cleanup(emptySet(), session); return@withContext Result.success() }
            val prefs = app.settings.flow.first()
            if(prefs.wifiOnly && app.getSystemService(android.net.ConnectivityManager::class.java).isActiveNetworkMetered) return@withContext Result.retry()
            try {
                setForeground(getForegroundInfo())
                app.repository.initialize()
                check(session == app.repository.session())
                val nodes = app.repository.snapshot()
                for(stored in dao.pins()) {
                    ensureActive(); if(stored.session != session && stored.session != -1L) continue
                    val pin = if(stored.session == -1L) stored.copy(session = session).also { pin -> app.repository.accountWrite(session) { dao.savePin(pin) } } else stored
                    val root = nodes.firstOrNull { it.id == pin.id }
                    val available = root != null && !hiddenNode(root, nodes)
                    val files = if(!available) emptyList() else if(pin.folder) visibleDescendants(nodes, pin.id).filterNot { it.folder } else listOf(root!!)
                    if(!available) { dao.pinProgress(pin.id, session, "missing", 0, 0); continue }
                    dao.pinProgress(pin.id, session, "syncing", 0, files.size)
                    var done = 0
                    for(node in files) {
                        ensureActive(); check(session == app.repository.session())
                        if(dao.pin(pin.id)?.session != session) break
                        app.repository.saveOffline(node, session)
                        dao.pinProgress(pin.id, session, "syncing", ++done, files.size)
                    }
                    if(dao.pin(pin.id)?.session == session) dao.pinProgress(pin.id, session, "available", done, files.size)
                }
                cleanup(coveredOfflineIds(nodes, dao.pins().filter { it.session == session }), session)
                Result.success()
            } catch(e: CancellationException) { throw e }
            catch(_: Exception) {
                for(pin in dao.pins().filter { it.session == session && it.status == "syncing" }) dao.pinProgress(pin.id, session, "waiting", pin.done, pin.total)
                Result.retry()
            }
        }
    }
    private suspend fun cleanup(covered: Set<String>, session: Long) = app.repository.accountWrite(session) {
        val dao = app.database.cache()
        for(row in dao.allOffline()) if(row.id !in covered) { app.mediaCache.deleteWhenUnused(File(row.path)); dao.removeOffline(row.id) }
        val tracked = dao.allOffline().map { File(it.path).canonicalPath }.toSet()
        File(app.filesDir, "offline").listFiles()?.filter { it.canonicalPath !in tracked }?.forEach { app.mediaCache.deleteWhenUnused(it) }
    }
    companion object {
        suspend fun schedule(app: AbrgramApplication) = app.offlineScheduleGate.withLock {
            val unfinished = WorkManager.getInstance(app).getWorkInfosForUniqueWork("offline-sync").awaitValue().filter { !it.state.isFinished }
            if(unfinished.any { it.state != WorkInfo.State.RUNNING }) return@withLock
            val wifi = app.settings.flow.first().wifiOnly
            val request = OneTimeWorkRequestBuilder<OfflineWorker>().setConstraints(Constraints.Builder().setRequiredNetworkType(if(wifi) NetworkType.UNMETERED else NetworkType.CONNECTED).build()).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).addTag("offline").build()
            WorkManager.getInstance(app).enqueueUniqueWork("offline-sync", ExistingWorkPolicy.APPEND_OR_REPLACE, request).await()
        }
        fun ensurePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<OfflineWorker>(15, TimeUnit.MINUTES).setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).addTag("offline").build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("offline-periodic", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
