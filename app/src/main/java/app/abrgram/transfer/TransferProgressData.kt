package app.abrgram.transfer

import androidx.work.Data
import androidx.work.workDataOf

object TransferProgressData {
    fun encode(id: String, progress: UploadProgress): Data = workDataOf(
        "transfer_id" to id, "uploaded_bytes" to progress.uploaded, "total_bytes" to progress.total,
        "bytes_per_second" to progress.bytesPerSecond, "remaining_seconds" to (progress.remainingSeconds ?: -1L),
        "phase" to progress.phase
    )
    fun decode(data: Data): Pair<String, UploadProgress>? {
        val id = data.getString("transfer_id") ?: return null
        return id to UploadProgress(
            data.getLong("uploaded_bytes", 0), data.getLong("total_bytes", 0), data.getLong("bytes_per_second", 0),
            data.getLong("remaining_seconds", -1).takeIf { it >= 0 }, data.getString("phase") ?: "preparing"
        )
    }
}
