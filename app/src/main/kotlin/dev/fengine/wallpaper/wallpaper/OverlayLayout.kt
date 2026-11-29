package dev.fengine.wallpaper.wallpaper

import dev.fengine.wallpaper.data.ClockPlacement
import dev.fengine.wallpaper.data.ParallaxStrength
import dev.fengine.wallpaper.ui.Palette

/**
 * Pure placement, depth-parallax, contrast, atmosphere, and ambient-text rules for the dynamic
 * clock & info overlay on Motion (Home) and the Screen saver. Property-tested in
 * `invariants/OverlayLayoutProperties`.
 */
object OverlayLayout {
    enum class Zone {
        TOP,
        CENTER,
        BOTTOM,
    }

    /** Measured visual properties of one vertical band of a photo. */
    data class ZoneScore(
        val zone: Zone,
        /** Luminance standard deviation / busyness in 0..1 (lower = calmer background). */
        val busyness: Double,
        /** True when a detected face overlaps this band. */
        val hasFace: Boolean,
        /** Mean WCAG relative luminance in 0..1. */
        val avgLuminance: Double,
    )

    /**
     * Picks the vertical band for the clock. Explicit placements always win; AUTO prefers the
     * calmest band without a face, falling back to the calmest band overall (and TOP if empty).
     */
    fun chooseZone(placement: ClockPlacement, scores: List<ZoneScore>): Zone =
        when (placement) {
            ClockPlacement.TOP -> Zone.TOP
            ClockPlacement.CENTER -> Zone.CENTER
            ClockPlacement.BOTTOM -> Zone.BOTTOM
            ClockPlacement.AUTO -> {
                if (scores.isEmpty()) Zone.TOP
                else {
                    val faceFree = scores.filterNot { it.hasFace }
                    (faceFree.ifEmpty { scores }).minBy { it.busyness }.zone
                }
            }
        }

    /** Safe vertical anchor in pixels inside the surface, clear of status bar and bottom dock. */
    fun anchorY(zone: Zone, surfaceHeight: Int): Float {
        val h = surfaceHeight.coerceAtLeast(1).toFloat()
        val frac =
            when (zone) {
                Zone.TOP -> 0.24f
                Zone.CENTER -> 0.50f
                Zone.BOTTOM -> 0.74f
            }
        return h * frac
    }

    /**
     * Horizontal parallax shift in pixels for the clock/overlay layer. Uses a smaller factor than
     * the background photo so the clock glides at a distinct foreground depth plane.
     */
    fun parallaxShift(
        xOffset: Float,
        surfaceWidth: Int,
        strength: ParallaxStrength,
        depthFactor: Float = 0.45f,
    ): Float {
        val w = surfaceWidth.coerceAtLeast(1).toFloat()
        val centered = xOffset.coerceIn(0f, 1f) - 0.5f
        return -centered * w * strength.fraction * depthFactor.coerceIn(0f, 1f)
    }

    /**
     * High-contrast text colour (always >= 4.5:1 against the zone's average luminance) plus an
     * optional shadow/scrim alpha when the zone is busy.
     */
    data class OverlayColors(val textArgb: Int, val scrimAlpha: Float)

    fun colors(avgLuminance: Double, busyness: Double, accentArgb: Int? = null): OverlayColors {
        val lum = avgLuminance.coerceIn(0.0, 1.0)
        val lightText = ClockLegibility.contrast(1.0, lum) >= ClockLegibility.contrast(0.0, lum)
        val base = if (lightText) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
        val tinted =
            accentArgb?.let { seed ->
                val h = Palette.hsl(seed)
                val cand =
                    Palette.argb(
                        Palette.Hsl(h.h, minOf(h.s, 0.35f), if (lightText) 0.94f else 0.14f)
                    )
                if (ClockLegibility.contrast(Palette.luminance(cand), lum) >= 4.5) cand else base
            } ?: base
        val scrim =
            when {
                busyness > 0.22 -> 0.34f
                busyness > 0.14 -> 0.22f
                else -> 0.10f
            }
        return OverlayColors(tinted, scrim)
    }

    /**
     * Subtle local time-of-day atmosphere tint (ARGB with low alpha, zero network):
     * - Morning (6–10): soft warm mist
     * - Midday (11–15): transparent
     * - Golden hour (16–19): warm amber glow
     * - Night (20–5) or dark mode: calm cool dim
     */
    fun atmosphereTint(hourOfDay: Int, darkMode: Boolean): Int {
        val h = ((hourOfDay % 24) + 24) % 24
        return when {
            darkMode || h >= 21 || h < 6 -> 0x38081020 // calm cool night dim (~22%)
            h in 6..9 -> 0x18FFE8C8 // soft morning warmth (~9%)
            h in 16..20 -> 0x22FFB86C // golden hour amber (~13%)
            else -> 0x00000000
        }
    }

    /**
     * Combines date, optional next calendar event, and optional local weather string into one calm
     * line under the clock, bounding total length so it never wraps wildly.
     */
    fun formatAmbientLine(
        dateText: String,
        eventText: String? = null,
        weatherText: String? = null,
        maxEventChars: Int = 28,
    ): String {
        val parts = mutableListOf<String>()
        dateText.trim().takeIf { it.isNotEmpty() }?.let { parts += it }
        weatherText?.trim()?.takeIf { it.isNotEmpty() }?.let { parts += it.take(24) }
        eventText
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { ev ->
                parts +=
                    if (ev.length > maxEventChars) ev.take(maxEventChars - 1).trimEnd() + "…"
                    else ev
            }
        return parts.joinToString(" · ")
    }
}
