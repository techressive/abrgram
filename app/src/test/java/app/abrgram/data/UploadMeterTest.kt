package app.abrgram.data

import app.abrgram.transfer.UploadMeter
import app.abrgram.transfer.UploadProgress
import org.junit.Assert.*
import org.junit.Test

class UploadMeterTest {
    @Test fun resumedBytesAreNotCountedAsNewTraffic() {
        val meter = UploadMeter()
        val initial = meter.sample(5_000_000, 10_000_000, 1000)
        assertEquals(50, initial.percent)
        assertEquals(0L, initial.bytesPerSecond)
        assertNull(initial.remainingSeconds)
        val next = meter.sample(6_000_000, 10_000_000, 2000)
        assertEquals(1_000_000L, next.bytesPerSecond)
        assertEquals(4L, next.remainingSeconds)
        assertEquals(60, next.percent)
    }
    @Test fun stallClearsSpeedAndEstimate() {
        val meter = UploadMeter()
        meter.sample(0, 1000, 0)
        assertEquals(100L, meter.sample(100, 1000, 1000).bytesPerSecond)
        val stall = meter.sample(100, 1000, 2000)
        assertEquals(0L, stall.bytesPerSecond)
        assertNull(stall.remainingSeconds)
        assertEquals(10, stall.percent)
    }
    @Test fun retryAndClockResetRebaselineWithoutNegativeSpeed() {
        val meter = UploadMeter()
        meter.sample(800, 1000, 1000)
        assertEquals(0L, meter.sample(100, 1000, 2000).bytesPerSecond)
        assertEquals(0L, meter.sample(200, 1000, 1500).bytesPerSecond)
        assertEquals(100L, meter.sample(300, 1000, 2500).bytesPerSecond)
    }
    @Test fun zeroAndOversizedCountersStayBounded() {
        val meter = UploadMeter()
        assertEquals(0, meter.sample(-1, -1, 0).percent)
        val completed = meter.sample(2000, 1000, 1000)
        assertEquals(100, completed.percent)
        assertEquals(1000L, completed.uploaded)
        assertNull(completed.remainingSeconds)
        assertEquals(0f, UploadProgress(total = 0).fraction, 0f)
    }
    @Test fun concurrentFilesHaveIndependentSpeedAndEta() {
        val first = UploadMeter(); val second = UploadMeter()
        first.sample(0, 1000, 0); second.sample(500, 2000, 0)
        val firstProgress = first.sample(100, 1000, 1000)
        val secondProgress = second.sample(1000, 2000, 1000)
        assertEquals(100L, firstProgress.bytesPerSecond)
        assertEquals(500L, secondProgress.bytesPerSecond)
        assertEquals(9L, firstProgress.remainingSeconds)
        assertEquals(2L, secondProgress.remainingSeconds)
    }
    @Test fun etaRoundsUpAndUsesActualElapsedTime() {
        val meter = UploadMeter()
        meter.sample(0, 1001, 0)
        val progress = meter.sample(300, 1001, 1500)
        assertEquals(200L, progress.bytesPerSecond)
        assertEquals(4L, progress.remainingSeconds)
    }
}
