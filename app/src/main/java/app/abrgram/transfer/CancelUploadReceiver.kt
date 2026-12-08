package app.abrgram.transfer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.abrgram.AbrgramApplication
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

class CancelUploadReceiver: BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("transfer_id") ?: return
        val session = intent.getLongExtra("session", -1)
        if(session < 0) return
        val pending = goAsync()
        val app = context.applicationContext as AbrgramApplication
        app.scope.launch {
            try { withTimeout(8_000) { UploadWorker.cancel(app, id, session) } }
            catch(_: Exception) { /* WorkManager/account lifecycle may already have removed this work. */ }
            finally { pending.finish() }
        }
    }
}
