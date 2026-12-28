package dev.fengine.wallpaper.wallpaper

import android.graphics.Bitmap
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import dev.fengine.wallpaper.smart.Outside
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * On-device foreground subject cutout via ML Kit Subject Segmentation, used to layer the dynamic
 * clock behind people and foreground subjects (iOS-style depth). Fails gracefully to null when the
 * Play Services module is not ready or no subject is found.
 */
object SubjectCutout {
    private const val TAG = "SubjectCutout"
    private const val TIMEOUT_MS = 4_000L
    const val MAX_SEGMENT_EDGE = 1024

    /**
     * Computes the downscaled `(width, height)` for segmentation so the longest edge never exceeds
     * [maxEdge] while preserving aspect ratio. Returns `(width, height)` unchanged if already
     * within bounds.
     */
    fun targetSize(width: Int, height: Int, maxEdge: Int = MAX_SEGMENT_EDGE): Pair<Int, Int> {
        if (width <= 0 || height <= 0 || maxEdge <= 0) return width to height
        val longest = maxOf(width, height)
        if (longest <= maxEdge) return width to height
        val scale = maxEdge.toDouble() / longest.toDouble()
        val tw = (width * scale).roundToInt().coerceIn(1, maxEdge)
        val th = (height * scale).roundToInt().coerceIn(1, maxEdge)
        return tw to th
    }

    /**
     * Extracts a transparent-background foreground bitmap matching [source]'s aspect ratio (scaled
     * down to [MAX_SEGMENT_EDGE] for fast inference). Caller owns and recycles the returned bitmap.
     */
    suspend fun extract(source: Bitmap): Bitmap? {
        if (source.isRecycled || source.width < 64 || source.height < 64) return null
        val soft =
            if (source.config == Bitmap.Config.HARDWARE) {
                runCatching { source.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
                    ?: return null
            } else source
        val (tw, th) = targetSize(soft.width, soft.height)
        val input =
            if (tw != soft.width || th != soft.height) {
                runCatching { Bitmap.createScaledBitmap(soft, tw, th, true) }.getOrNull()
                    ?: run {
                        if (soft !== source) soft.recycle()
                        return null
                    }
            } else soft
        if (input !== soft && soft !== source) soft.recycle()
        val options = SubjectSegmenterOptions.Builder().enableForegroundBitmap().build()
        val segmenter = SubjectSegmentation.getClient(options)
        return try {
            Outside.within(TIMEOUT_MS, "subject segmentation") {
                    suspendCancellableCoroutine<Bitmap?> { cont ->
                        segmenter
                            .process(InputImage.fromBitmap(input, 0))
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
            if (input !== source && !input.isRecycled) input.recycle()
            if (soft !== source && !soft.isRecycled) soft.recycle()
        }
    }
}
