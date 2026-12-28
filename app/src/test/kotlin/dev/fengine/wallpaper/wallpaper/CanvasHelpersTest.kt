package dev.fengine.wallpaper.wallpaper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CanvasHelpersTest {
    @Test
    fun targetSizeLeavesSmallImagesUnchanged() {
        assertEquals(800 to 600, SubjectCutout.targetSize(800, 600))
        assertEquals(1024 to 1024, SubjectCutout.targetSize(1024, 1024))
        assertEquals(64 to 1024, SubjectCutout.targetSize(64, 1024))
    }

    @Test
    fun targetSizeDownscalesLandscapePreservingAspectRatio() {
        assertEquals(1024 to 512, SubjectCutout.targetSize(4096, 2048))
        assertEquals(1024 to 768, SubjectCutout.targetSize(4000, 3000))
    }

    @Test
    fun targetSizeDownscalesPortraitPreservingAspectRatio() {
        assertEquals(512 to 1024, SubjectCutout.targetSize(1500, 3000))
        assertEquals(768 to 1024, SubjectCutout.targetSize(3000, 4000))
    }

    @Test
    fun targetSizeRespectsCustomMaxEdgeAndClampsExtremeRatios() {
        assertEquals(512 to 256, SubjectCutout.targetSize(2000, 1000, maxEdge = 512))
        assertEquals(1024 to 1, SubjectCutout.targetSize(10_000, 1))
        assertEquals(1 to 1024, SubjectCutout.targetSize(1, 10_000))
    }

    @Test
    fun sanitizeWeatherCombinesAndTrimsFields() {
        assertEquals("72° Clear", AmbientFeed.sanitizeWeather(" 72° ", " Clear "))
        assertEquals("68°F", AmbientFeed.sanitizeWeather("68°F", null))
        assertEquals("Overcast", AmbientFeed.sanitizeWeather(null, "Overcast"))
        assertEquals("", AmbientFeed.sanitizeWeather(null, null))
        assertEquals("", AmbientFeed.sanitizeWeather("   ", "\t\n"))
    }

    @Test
    fun sanitizeWeatherStripsControlCharsAndCapsLength() {
        assertEquals(
            "72° F Partly Cloudy",
            AmbientFeed.sanitizeWeather("72°\n\tF", "Partly\r\nCloudy"),
        )
        val longResult =
            AmbientFeed.sanitizeWeather(
                "102°F",
                "Thunderstorms with heavy rain and gusty winds",
            )
        assertTrue("expected <= 32 chars, got ${longResult.length}", longResult.length <= 32)
        assertEquals(longResult.trimEnd(), longResult)
    }

    @Test
    fun clampedTtlMinutesEnforcesBounds() {
        assertEquals(5, AmbientFeed.clampedTtlMinutes(-10))
        assertEquals(5, AmbientFeed.clampedTtlMinutes(0))
        assertEquals(5, AmbientFeed.clampedTtlMinutes(4))
        assertEquals(5, AmbientFeed.clampedTtlMinutes(5))
        assertEquals(180, AmbientFeed.clampedTtlMinutes(180))
        assertEquals(720, AmbientFeed.clampedTtlMinutes(720))
        assertEquals(720, AmbientFeed.clampedTtlMinutes(721))
        assertEquals(720, AmbientFeed.clampedTtlMinutes(10_000))
    }
}
