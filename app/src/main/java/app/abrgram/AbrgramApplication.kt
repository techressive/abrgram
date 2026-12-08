package app.abrgram

import android.app.Application
import app.abrgram.data.*
import app.abrgram.telegram.TelegramClient
import kotlinx.coroutines.*

class AbrgramApplication: Application() {
    val uploadControls = app.abrgram.transfer.TransferGate()
    val uploadGate = app.abrgram.transfer.TransferGate()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val database by lazy { AbrgramDatabase.open(this) }
    val telegram by lazy { TelegramClient(this, scope) }
    val repository by lazy { CloudRepository(this, telegram, database.cache()) }
    val settings by lazy { Settings(this) }
}
