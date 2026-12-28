package dev.fengine.wallpaper.invariants

import dev.fengine.wallpaper.data.Health
import dev.fengine.wallpaper.ui.HomeNotice
import net.jqwik.api.ForAll
import net.jqwik.api.Property
import net.jqwik.api.constraints.IntRange
import net.jqwik.api.constraints.LongRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

/**
 * Home shows at most one notice above the Groups photo rail, in strict priority order: Health >
 * MotionLost > OrphanPhotos > MotionOffer.
 */
class HomeNoticeProperties {
    private val sampleHealth = Health.Line("Rotation delayed.", Health.Fix.APP_SLEEP)

    @Property(tries = 300)
    fun healthAlwaysWins(
        @ForAll @LongRange(min = 0, max = 10_000) motionLostAt: Long,
        @ForAll motionOn: Boolean,
        @ForAll @IntRange(min = 0, max = 50) orphanPhotos: Int,
        @ForAll motionOffered: Boolean,
        @ForAll @LongRange(min = 0, max = 10_000) lastRotationAt: Long,
    ) {
        val picked =
            HomeNotice.pick(
                health = sampleHealth,
                motionLostAt = motionLostAt,
                motionOn = motionOn,
                orphanPhotos = orphanPhotos,
                motionOffered = motionOffered,
                lastRotationAt = lastRotationAt,
            )
        assertEquals(HomeNotice.Health(sampleHealth), picked)
    }

    @Property(tries = 300)
    fun motionLostBeatsOrphansAndOffer(
        @ForAll @LongRange(min = 1, max = 10_000) motionLostAt: Long,
        @ForAll @IntRange(min = 0, max = 50) orphanPhotos: Int,
        @ForAll motionOffered: Boolean,
        @ForAll @LongRange(min = 0, max = 10_000) lastRotationAt: Long,
    ) {
        val picked =
            HomeNotice.pick(
                health = null,
                motionLostAt = motionLostAt,
                motionOn = false,
                orphanPhotos = orphanPhotos,
                motionOffered = motionOffered,
                lastRotationAt = lastRotationAt,
            )
        assertEquals(HomeNotice.MotionLost(motionLostAt), picked)
    }

    @Property(tries = 300)
    fun orphansBeatMotionOffer(
        @ForAll @IntRange(min = 1, max = 50) orphanPhotos: Int,
        @ForAll motionOn: Boolean,
        @ForAll motionOffered: Boolean,
        @ForAll @LongRange(min = 0, max = 10_000) lastRotationAt: Long,
    ) {
        val picked =
            HomeNotice.pick(
                health = null,
                motionLostAt = 0L,
                motionOn = motionOn,
                orphanPhotos = orphanPhotos,
                motionOffered = motionOffered,
                lastRotationAt = lastRotationAt,
            )
        assertEquals(HomeNotice.OrphanPhotos(orphanPhotos), picked)
    }

    @Property(tries = 300)
    fun strictPriorityAndNullWhenAllClear(
        @ForAll hasHealth: Boolean,
        @ForAll @LongRange(min = 0, max = 10_000) motionLostAt: Long,
        @ForAll motionOn: Boolean,
        @ForAll @IntRange(min = 0, max = 50) orphanPhotos: Int,
        @ForAll motionOffered: Boolean,
        @ForAll @LongRange(min = 0, max = 10_000) lastRotationAt: Long,
    ) {
        val health = if (hasHealth) sampleHealth else null
        val picked =
            HomeNotice.pick(
                health = health,
                motionLostAt = motionLostAt,
                motionOn = motionOn,
                orphanPhotos = orphanPhotos,
                motionOffered = motionOffered,
                lastRotationAt = lastRotationAt,
            )
        val motionLost = motionLostAt > 0L && !motionOn
        val orphans = orphanPhotos > 0
        val offer = !motionOffered && !motionOn && lastRotationAt > 0L

        when {
            hasHealth -> assertTrue(picked is HomeNotice.Health)
            motionLost -> assertTrue(picked is HomeNotice.MotionLost)
            orphans -> assertTrue(picked is HomeNotice.OrphanPhotos)
            offer -> assertEquals(HomeNotice.MotionOffer, picked)
            else -> assertNull(picked)
        }
    }
}
