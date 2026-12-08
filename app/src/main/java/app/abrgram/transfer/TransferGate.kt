package app.abrgram.transfer

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Retried attempts share a lock until the cancelled attempt has released its resources. */
class TransferGate {
    private class Entry(val mutex: Mutex = Mutex(), var users: Int = 0)
    private val entries = ConcurrentHashMap<String, Entry>()
    suspend fun <T> withTransfer(id: String, block: suspend () -> T): T {
        val entry = entries.compute(id) { _, current -> (current ?: Entry()).also { it.users++ } }!!
        try { return entry.mutex.withLock { block() } }
        finally { entries.compute(id) { _, current -> check(current === entry); entry.users--; entry.takeIf { it.users > 0 } } }
    }
}

fun canCancelUpload(status: String, percent: Int, phase: String? = null) =
    status in setOf("queued", "scheduled", "waiting", "running", "paused") && percent < 100 && phase != "confirming"
