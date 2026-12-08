package app.abrgram

import android.app.Application
import app.abrgram.data.*
import app.abrgram.telegram.TelegramClient
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

class AbrgramApplication: Application() {
    val uploadControls = app.abrgram.transfer.TransferGate()
    val uploadGate = app.abrgram.transfer.TransferGate()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val queueControl = kotlinx.coroutines.sync.Mutex()
    val offlineScheduleGate = kotlinx.coroutines.sync.Mutex()
    val offlineGate = kotlinx.coroutines.sync.Mutex()
    val thumbnailGate = app.abrgram.transfer.TransferGate()
    val thumbnailSlots = kotlinx.coroutines.sync.Semaphore(2)
    val offlineRevision = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val downloadGate = kotlinx.coroutines.sync.Mutex()
    val mediaCache by lazy { MediaCache(java.io.File(cacheDir, "cloud")) }
    val uploadQueue by lazy { app.abrgram.transfer.UploadQueue(this) }
    override fun onCreate() { super.onCreate(); scope.launch { val prefs = settings.flow.first(); mediaCache.limitBytes = prefs.cacheMiB * 1024L * 1024; mediaCache.trim(); runCatching { uploadQueue.pump() }; app.abrgram.transfer.OfflineWorker.ensurePeriodic(this@AbrgramApplication) } }
    val database by lazy { AbrgramDatabase.open(this) }
    val telegram by lazy { TelegramClient(this, scope) }
    val repository by lazy { CloudRepository(this, telegram, database.cache()) }
    val settings by lazy { Settings(this) }
}
