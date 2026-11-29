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
    fun drawAtmosphereAndScrim(
        canvas: Canvas,
        width: Int,
        height: Int,
        atmosphere: Boolean,
        legibilityScrim: Boolean,
        darkMode: Boolean,
    ) {
        if (width <= 0 || height <= 0) return
        if (atmosphere) {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val tint = OverlayLayout.atmosphereTint(hour, darkMode)
            if (Color.alpha(tint) > 0) canvas.drawColor(tint)
        }
        if (legibilityScrim) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            // Soft top and bottom gradient so status bar, clock, and bottom icons always read well.
            p.shader =
                LinearGradient(
                    0f,
                    0f,
                    0f,
                    height.toFloat(),
                    intArrayOf(0x55000000, 0x00000000, 0x00000000, 0x66000000),
                    floatArrayOf(0f, 0.28f, 0.72f, 1f),
                    Shader.TileMode.CLAMP,
                )
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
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
        val minEdge = minOf(width, height).toFloat()
        val cx = width / 2f + parallaxDx
        val cy = OverlayLayout.anchorY(zone, height)

        val shadowColor = Color.argb((colors.scrimAlpha * 255).toInt().coerceIn(0, 255), 0, 0, 0)
        val clockPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colors.textArgb
                textAlign = Paint.Align.CENTER
                setShadowLayer(minEdge * 0.018f, 0f, minEdge * 0.004f, shadowColor)
                typeface =
                    when (style) {
                        ClockStyle.EDITORIAL -> Typeface.create(Typeface.SERIF, Typeface.NORMAL)
                        ClockStyle.CLEAN -> Typeface.create("sans-serif-light", Typeface.NORMAL)
                        ClockStyle.STACKED -> Typeface.create("sans-serif-medium", Typeface.BOLD)
                        ClockStyle.OFF -> Typeface.DEFAULT
                    }
                textSize =
                    when (style) {
                        ClockStyle.STACKED -> minEdge * 0.20f
                        ClockStyle.EDITORIAL -> minEdge * 0.19f
                        else -> minEdge * 0.17f
                    }
            }

        val dateStr = SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(now)
        val ambient = OverlayLayout.formatAmbientLine(dateStr, eventText, weatherText)
        val subPaint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colors.textArgb
                alpha = 235
                textAlign = Paint.Align.CENTER
                textSize = minEdge * 0.036f
                typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                setShadowLayer(minEdge * 0.012f, 0f, minEdge * 0.003f, shadowColor)
            }

        if (style == ClockStyle.STACKED) {
            val hourFmt = SimpleDateFormat(if (is24Hour) "HH" else "hh", Locale.getDefault())
            val minFmt = SimpleDateFormat("mm", Locale.getDefault())
            val lineGap = clockPaint.textSize * 0.88f
            canvas.drawText(hourFmt.format(now), cx, cy - lineGap * 0.15f, clockPaint)
            canvas.drawText(minFmt.format(now), cx, cy + lineGap * 0.85f, clockPaint)
            canvas.drawText(ambient, cx, cy + lineGap * 1.18f, subPaint)
        } else {
            val timeFmt = SimpleDateFormat(if (is24Hour) "HH:mm" else "h:mm", Locale.getDefault())
            canvas.drawText(timeFmt.format(now), cx, cy, clockPaint)
            canvas.drawText(ambient, cx, cy + clockPaint.textSize * 0.34f, subPaint)
        }
    }
}
