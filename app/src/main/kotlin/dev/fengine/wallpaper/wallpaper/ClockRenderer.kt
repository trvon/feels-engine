package dev.fengine.wallpaper.wallpaper

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import dev.fengine.wallpaper.data.ClockStyle
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Shared editorial canvas renderer for the dynamic clock, ambient line (date, calendar, weather),
 * time-of-day atmosphere tint, and legibility scrim. Used by both Motion (`PhotoWallpaperService`)
 * and the Screen saver (`GroupDreamService`).
 */
object ClockRenderer {
    private val SCRIM_COLORS = intArrayOf(0x55000000, 0x00000000, 0x00000000, 0x66000000)
    private val SCRIM_STOPS = floatArrayOf(0f, 0.28f, 0.72f, 1f)

    private val editorialTypeface by lazy { Typeface.create(Typeface.SERIF, Typeface.NORMAL) }
    private val cleanTypeface by lazy { Typeface.create("sans-serif-light", Typeface.NORMAL) }
    private val stackedTypeface by lazy { Typeface.create("sans-serif-medium", Typeface.BOLD) }
    private val subTypeface by lazy { Typeface.create("sans-serif", Typeface.NORMAL) }

    private fun typefaceFor(style: ClockStyle): Typeface =
        when (style) {
            ClockStyle.EDITORIAL -> editorialTypeface
            ClockStyle.CLEAN -> cleanTypeface
            ClockStyle.STACKED -> stackedTypeface
            ClockStyle.OFF -> Typeface.DEFAULT
        }

    private class RenderCache {
        val calendar: Calendar = Calendar.getInstance()
        val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        var scrimHeight = -1

        val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        val subPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                typeface = subTypeface
            }

        private var locale: Locale? = null
        lateinit var dateFmt: SimpleDateFormat
        lateinit var hour24Fmt: SimpleDateFormat
        lateinit var hour12Fmt: SimpleDateFormat
        lateinit var minFmt: SimpleDateFormat
        lateinit var time24Fmt: SimpleDateFormat
        lateinit var time12Fmt: SimpleDateFormat

        fun ensureFormats() {
            val current = Locale.getDefault()
            if (current == locale) return
            locale = current
            dateFmt = SimpleDateFormat("EEE, MMM d", current)
            hour24Fmt = SimpleDateFormat("HH", current)
            hour12Fmt = SimpleDateFormat("hh", current)
            minFmt = SimpleDateFormat("mm", current)
            time24Fmt = SimpleDateFormat("HH:mm", current)
            time12Fmt = SimpleDateFormat("h:mm", current)
        }
    }

    private val cache =
        object : ThreadLocal<RenderCache>() {
            override fun initialValue(): RenderCache = RenderCache()
        }

    fun drawAtmosphereAndScrim(
        canvas: Canvas,
        width: Int,
        height: Int,
        atmosphere: Boolean,
        legibilityScrim: Boolean,
        darkMode: Boolean,
    ) {
        if (width <= 0 || height <= 0) return
        val rc = cache.get()!!
        if (atmosphere) {
            rc.calendar.timeInMillis = System.currentTimeMillis()
            val hour = rc.calendar.get(Calendar.HOUR_OF_DAY)
            val tint = OverlayLayout.atmosphereTint(hour, darkMode)
            if (Color.alpha(tint) > 0) canvas.drawColor(tint)
        }
        if (legibilityScrim) {
            // Soft top and bottom gradient so status bar, clock, and bottom icons always read well.
            if (rc.scrimHeight != height) {
                rc.scrimHeight = height
                rc.scrimPaint.shader =
                    LinearGradient(
                        0f,
                        0f,
                        0f,
                        height.toFloat(),
                        SCRIM_COLORS,
                        SCRIM_STOPS,
                        Shader.TileMode.CLAMP,
                    )
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), rc.scrimPaint)
        }
    }

    fun drawClockOverlay(
        canvas: Canvas,
        width: Int,
        height: Int,
        style: ClockStyle,
        zone: OverlayLayout.Zone,
        colors: OverlayLayout.OverlayColors,
        eventText: String?,
        weatherText: String?,
        parallaxDx: Float,
        is24Hour: Boolean,
        now: Date = Date(),
    ) {
        if (style == ClockStyle.OFF || width <= 0 || height <= 0) return
        val rc = cache.get()!!
        rc.ensureFormats()
        val minEdge = minOf(width, height).toFloat()
        val cx = width / 2f + parallaxDx
        val cy = OverlayLayout.anchorY(zone, height)

        val shadowColor = Color.argb((colors.scrimAlpha * 255).toInt().coerceIn(0, 255), 0, 0, 0)
        val clockPaint =
            rc.clockPaint.apply {
                color = colors.textArgb
                setShadowLayer(minEdge * 0.018f, 0f, minEdge * 0.004f, shadowColor)
                typeface = typefaceFor(style)
                textSize =
                    when (style) {
                        ClockStyle.STACKED -> minEdge * 0.20f
                        ClockStyle.EDITORIAL -> minEdge * 0.19f
                        else -> minEdge * 0.17f
                    }
            }

        val dateStr = rc.dateFmt.format(now)
        val ambient = OverlayLayout.formatAmbientLine(dateStr, eventText, weatherText)
        val subPaint =
            rc.subPaint.apply {
                color = colors.textArgb
                alpha = 235
                textSize = minEdge * 0.036f
                setShadowLayer(minEdge * 0.012f, 0f, minEdge * 0.003f, shadowColor)
            }

        if (style == ClockStyle.STACKED) {
            val hourFmt = if (is24Hour) rc.hour24Fmt else rc.hour12Fmt
            val lineGap = clockPaint.textSize * 0.88f
            canvas.drawText(hourFmt.format(now), cx, cy - lineGap * 0.15f, clockPaint)
            canvas.drawText(rc.minFmt.format(now), cx, cy + lineGap * 0.85f, clockPaint)
            canvas.drawText(ambient, cx, cy + lineGap * 1.18f, subPaint)
        } else {
            val timeFmt = if (is24Hour) rc.time24Fmt else rc.time12Fmt
            canvas.drawText(timeFmt.format(now), cx, cy, clockPaint)
            canvas.drawText(ambient, cx, cy + clockPaint.textSize * 0.34f, subPaint)
        }
    }
}
