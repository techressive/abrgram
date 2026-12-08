package app.abrgram.data

import app.abrgram.transfer.TransferGate
import app.abrgram.transfer.awaitSendStart
import app.abrgram.transfer.canCancelUpload
import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TransferGateTest {
    @Test fun cancelIsAvailableBeforeFinalPublicationOnly() {
        for(status in listOf("queued", "waiting", "running")) assertTrue(canCancelUpload(status, 30))
        for(status in listOf("failed", "cancelled", "complete")) assertFalse(canCancelUpload(status, 30))
        assertFalse(canCancelUpload("waiting", 100))
        assertFalse(canCancelUpload("queued", 100))
        assertFalse(canCancelUpload("running", 100))
        assertFalse(canCancelUpload("running", 90, "confirming"))
    }
    @Test fun retryWaitsForCancelledAttemptsCleanupWhileOtherFilesProceed() = runTest {
        val gate = TransferGate()
        val cleanup = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        val first = launch {
            gate.withTransfer("a") {
                try { events += "started"; awaitCancellation() }
                finally { withContext(NonCancellable) { cleanup.await(); events += "cleaned" } }
            }
        }
        runCurrent(); first.cancel(); runCurrent()
        val retry = launch { gate.withTransfer("a") { events += "retried" } }
        val other = launch { gate.withTransfer("b") { events += "other file" } }
        runCurrent()
        assertEquals(listOf("started", "other file"), events)
        cleanup.complete(Unit)
        joinAll(first, retry, other)
        assertEquals(listOf("started", "other file", "cleaned", "retried"), events)
    }
    @Test fun cancelledWaiterCannotLeaveAStuckGate() = runTest {
        val gate = TransferGate(); val release = CompletableDeferred<Unit>()
        val first = launch { gate.withTransfer("a") { release.await() } }
        runCurrent()
        val waiter = launch { gate.withTransfer("a") { fail("cancelled waiter entered") } }
        runCurrent(); waiter.cancelAndJoin(); release.complete(Unit); first.join()
        var entered = false
        gate.withTransfer("a") { entered = true }
        assertTrue(entered)
    }
    @Test fun cancelBeforeNativeResponseKeepsRetryBehindLateCleanup() = runTest {
        val gate = TransferGate(); val native = CompletableDeferred<Long>(); val cleaned = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        val sending = launch {
            gate.withTransfer("a") {
                awaitSendStart(native) { id ->
                    events += "cleanup $id"
                    cleaned.await()
                    events += "cleanup finished"
                }
            }
        }
        runCurrent(); sending.cancel(); runCurrent()
        val retry = launch { gate.withTransfer("a") { events += "retried" } }
        runCurrent(); assertTrue(events.isEmpty())
        native.complete(123L); runCurrent()
        assertEquals(listOf("cleanup 123"), events)
        cleaned.complete(Unit); joinAll(sending, retry)
        assertEquals(listOf("cleanup 123", "cleanup finished", "retried"), events)
    }
    @Test fun clientClosureReleasesCancelledStartWithoutDeletingAnything() = runTest {
        val native = CompletableDeferred<Long>(); var deleted = false
        val sending = launch { awaitSendStart(native) { deleted = true } }
        runCurrent(); sending.cancel(); runCurrent()
        native.completeExceptionally(IllegalStateException("client closed"))
        sending.join(); assertFalse(deleted)
    }

    @Test fun failedConfirmationCannotMakePublishedUploadCancellableAgain() {
        // Metadata can be acknowledged before post-ack sync fails and schedules another attempt.
        assertFalse(canCancelUpload("running", 100, "confirming"))
        assertFalse(canCancelUpload("waiting", 100))
        assertFalse(canCancelUpload("queued", 100))
        assertFalse(canCancelUpload("failed", 100))
    }

}
