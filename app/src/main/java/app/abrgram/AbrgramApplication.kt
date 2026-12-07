package app.abrgram

import android.app.Application
import app.abrgram.data.*
import app.abrgram.telegram.TelegramClient
import kotlinx.coroutines.*

class AbrgramApplication: Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val database by lazy { AbrgramDatabase.open(this) }
    private val runtime by lazy { RuntimeFactory.create(this) }
    val authentication get() = runtime.authentication
    val telegram get() = authentication as? TelegramClient ?: error("Telegram is unavailable in the interface demo")
    val repository get() = runtime.repository
    val settings by lazy { Settings(this) }
}
