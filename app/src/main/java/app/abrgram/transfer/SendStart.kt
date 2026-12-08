package app.abrgram.transfer

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Keep the attempt's gate until even a late native send response has been cleaned up. */
suspend fun <T: Any> awaitSendStart(response: Deferred<T>, cancelPending: suspend (T) -> Unit): T {
    try { return response.await() }
    catch(e: CancellationException) {
        withContext(NonCancellable) {
            try { cancelPending(response.await()) }
            catch(_: Exception) { /* A closed client/failed request has no pending message to remove. */ }
        }
        throw e
    }
}
