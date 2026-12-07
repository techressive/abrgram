package app.abrgram.transfer

import kotlin.math.ceil

data class UploadProgress(
    val uploaded: Long = 0,
    val total: Long = 0,
    val bytesPerSecond: Long = 0,
    val remainingSeconds: Long? = null,
    val phase: String = "preparing"
) {
    val fraction: Float get() = if(total > 0) (uploaded.toDouble() / total).coerceIn(0.0, 1.0).toFloat() else 0f
    val percent: Int get() = (fraction * 100).toInt()
}

/** Measure only bytes transferred between samples, using Android's monotonic clock at the call site. */
class UploadMeter {
    private var previousBytes: Long? = null
    private var previousTime = 0L
    fun sample(uploaded: Long, total: Long, nowMillis: Long): UploadProgress {
        val safeTotal = total.coerceAtLeast(0)
        val bytes = uploaded.coerceAtLeast(0).let { if(safeTotal > 0) it.coerceAtMost(safeTotal) else it }
        val elapsed = nowMillis - previousTime
        val previous = previousBytes
        val speed = if(previous != null && bytes >= previous && elapsed > 0)
            ((bytes - previous).toDouble() * 1000 / elapsed).coerceAtMost(Long.MAX_VALUE.toDouble()).toLong() else 0L
        previousBytes = bytes; previousTime = nowMillis
        val remaining = if(speed > 0 && safeTotal > bytes) ceil((safeTotal - bytes).toDouble() / speed).toLong() else null
        return UploadProgress(bytes, safeTotal, speed, remaining, "uploading")
    }
}
