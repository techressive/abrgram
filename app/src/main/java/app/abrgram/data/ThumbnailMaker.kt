package app.abrgram.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import java.io.File

object ThumbnailMaker {
    fun create(source: File, mime: String, target: File): Pair<Int, Int>? {
        var original: Bitmap? = null; var scaled: Bitmap? = null
        try {
            original = when {
                mime.startsWith("image/") -> {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(source.path, bounds)
                    if(bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
                    var sample = 1
                    while(bounds.outWidth / sample > 640 || bounds.outHeight / sample > 640) sample *= 2
                    BitmapFactory.decodeFile(source.path, BitmapFactory.Options().apply { inSampleSize = sample })
                }
                mime.startsWith("video/") -> {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(source.path)
                        if(Build.VERSION.SDK_INT >= 27) retriever.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 320, 320) else retriever.getFrameAtTime(0)
                    } finally { retriever.release() }
                }
                else -> return null
            }
            val bitmap = original ?: return null
            val ratio = minOf(320.0 / bitmap.width, 320.0 / bitmap.height, 1.0)
            scaled = Bitmap.createScaledBitmap(bitmap, (bitmap.width * ratio).toInt().coerceAtLeast(1), (bitmap.height * ratio).toInt().coerceAtLeast(1), true)
            target.parentFile?.mkdirs()
            target.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 75, it) }
            if(target.length() >= 200_000) { target.delete(); return null }
            return scaled.width to scaled.height
        } catch(_: Exception) { target.delete(); return null }
        catch(_: OutOfMemoryError) { target.delete(); return null }
        finally { if(scaled !== original) scaled?.recycle(); original?.recycle() }
    }
}
