package dev.fengine.wallpaper.invariants

import dev.fengine.wallpaper.data.ClockPlacement
import dev.fengine.wallpaper.data.ParallaxStrength
import dev.fengine.wallpaper.ui.Palette
import dev.fengine.wallpaper.wallpaper.ClockLegibility
import dev.fengine.wallpaper.wallpaper.OverlayLayout
import kotlin.math.abs
import net.jqwik.api.Arbitraries
import net.jqwik.api.Arbitrary
import net.jqwik.api.ForAll
import net.jqwik.api.Property
import net.jqwik.api.Provide
import net.jqwik.api.constraints.DoubleRange
import net.jqwik.api.constraints.FloatRange
import net.jqwik.api.constraints.IntRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

/** Pure invariants for dynamic clock placement, depth parallax, contrast, and ambient copy. */
class OverlayLayoutProperties {
    @Provide fun colors(): Arbitrary<Int> = Arbitraries.integers().map { it or (0xFF shl 24) }

    @Property(tries = 500)
    fun autoPlacementPrefersFaceFreeCalmestZone(
        @ForAll @DoubleRange(min = 0.0, max = 1.0) bTop: Double,
        @ForAll @DoubleRange(min = 0.0, max = 1.0) bMid: Double,
        @ForAll @DoubleRange(min = 0.0, max = 1.0) bBot: Double,
        @ForAll fTop: Boolean,
        @ForAll fMid: Boolean,
        @ForAll fBot: Boolean,
    ) {
        val scores =
            listOf(
                OverlayLayout.ZoneScore(OverlayLayout.Zone.TOP, bTop, fTop, 0.4),
                OverlayLayout.ZoneScore(OverlayLayout.Zone.CENTER, bMid, fMid, 0.4),
                OverlayLayout.ZoneScore(OverlayLayout.Zone.BOTTOM, bBot, fBot, 0.4),
            )
        assertEquals(OverlayLayout.Zone.TOP, OverlayLayout.chooseZone(ClockPlacement.TOP, scores))
        assertEquals(
            OverlayLayout.Zone.CENTER,
            OverlayLayout.chooseZone(ClockPlacement.CENTER, scores),
        )
        assertEquals(
            OverlayLayout.Zone.BOTTOM,
            OverlayLayout.chooseZone(ClockPlacement.BOTTOM, scores),
        )

        val picked = OverlayLayout.chooseZone(ClockPlacement.AUTO, scores)
        val pickedScore = scores.first { it.zone == picked }
        val anyFaceFree = scores.any { !it.hasFace }
        if (anyFaceFree) {
            assertFalse(
                "AUTO chose a band with a face when a face-free band existed",
                pickedScore.hasFace,
            )
            assertTrue(scores.filterNot { it.hasFace }.all { pickedScore.busyness <= it.busyness })
        } else {
            assertTrue(scores.all { pickedScore.busyness <= it.busyness })
        }
    }

    @Property(tries = 500)
    fun anchorStaysInsideSafeVerticalBand(
        @ForAll zone: OverlayLayout.Zone,
        @ForAll @IntRange(min = 100, max = 5000) h: Int,
    ) {
        val y = OverlayLayout.anchorY(zone, h)
        assertTrue("y=$y out of safe band for h=$h", y >= h * 0.20f && y <= h * 0.80f)
    }

    @Property(tries = 500)
    fun parallaxShiftIsBoundedAndCentred(
        @ForAll @FloatRange(min = 0f, max = 1f) xOffset: Float,
        @ForAll @IntRange(min = 100, max = 4000) w: Int,
        @ForAll strength: ParallaxStrength,
    ) {
        val dx = OverlayLayout.parallaxShift(xOffset, w, strength)
        if (strength == ParallaxStrength.OFF) assertEquals(0f, dx, 1e-6f)
        assertTrue(abs(dx) <= w * strength.fraction * 0.5f + 1e-3f)
        assertEquals(0f, OverlayLayout.parallaxShift(0.5f, w, strength), 1e-5f)
    }

    @Property(tries = 1000)
    fun overlayTextAlwaysMeetsWcagContrast(
        @ForAll @DoubleRange(min = 0.0, max = 1.0) lum: Double,
        @ForAll @DoubleRange(min = 0.0, max = 1.0) busy: Double,
        @ForAll("colors") accent: Int,
    ) {
        val c = OverlayLayout.colors(lum, busy, accent)
        val ratio = ClockLegibility.contrast(Palette.luminance(c.textArgb), lum)
        assertTrue("contrast $ratio < 4.5 for lum=$lum", ratio >= 4.5)
        assertTrue(c.scrimAlpha in 0.05f..0.40f)
    }

    @Property(tries = 300)
    fun atmosphereTintIsSubtleForAnyHour(@ForAll hour: Int, @ForAll dark: Boolean) {
        val argb = OverlayLayout.atmosphereTint(hour, dark)
        val alpha = (argb ushr 24) and 0xFF
        assertTrue("atmosphere alpha too opaque: $alpha", alpha <= 0x40)
    }

    @Property(tries = 300)
    fun ambientLineFormatsCleanly(
        @ForAll date: String,
        @ForAll event: String?,
        @ForAll weather: String?,
    ) {
        val line = OverlayLayout.formatAmbientLine(date, event, weather, maxEventChars = 24)
        assertFalse(line.startsWith(" · "))
        assertFalse(line.endsWith(" · "))
        assertFalse(" ·  · " in line)
    }
}
