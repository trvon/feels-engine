package dev.fengine.wallpaper.wallpaper

import android.graphics.Bitmap
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import dev.fengine.wallpaper.smart.Outside
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * On-device foreground subject cutout via ML Kit Subject Segmentation, used to layer the dynamic
 * clock behind people and foreground subjects (iOS-style depth). Fails gracefully to null when the
 * Play Services module is not ready or no subject is found.
 */
object SubjectCutout {
    private const val TAG = "SubjectCutout"
    private const val TIMEOUT_MS = 4_000L

    /**
     * Extracts a transparent-background foreground bitmap matching [source]'s dimensions (scaled to
     * a moderate max edge for fast inference). Caller owns and recycles the returned bitmap.
     */
    suspend fun extract(source: Bitmap): Bitmap? {
        if (source.isRecycled || source.width < 64 || source.height < 64) return null
        val soft =
            if (source.config == Bitmap.Config.HARDWARE) {
                runCatching { source.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
                    ?: return null
            } else source
        val options = SubjectSegmenterOptions.Builder().enableForegroundBitmap().build()
        val segmenter = SubjectSegmentation.getClient(options)
        return try {
            Outside.within(TIMEOUT_MS, "subject segmentation") {
                    suspendCancellableCoroutine<Bitmap?> { cont ->
                        segmenter
                            .process(InputImage.fromBitmap(soft, 0))
                            .addOnSuccessListener { result ->
                                if (cont.isActive) cont.resume(result.foregroundBitmap)
                            }
                            .addOnFailureListener { e ->
                                if (cont.isActive) cont.resumeWithException(e)
                            }
                    }
                }
                .onFailure { Log.d(TAG, "subject cutout skipped: ${it.javaClass.simpleName}") }
                .getOrNull()
        } finally {
            runCatching { segmenter.close() }
            if (soft !== source) soft.recycle()
        }
    }
}
