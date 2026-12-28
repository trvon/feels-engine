package dev.fengine.wallpaper.ui

import dev.fengine.wallpaper.data.Health as WallpaperHealth

/**
 * Single-notice selector for Home (75/25 content-first viewport budget). At most one notice renders
 * between the headline and the Groups photo rail, in strict priority order: Health > MotionLost >
 * OrphanPhotos > MotionOffer.
 *
 * Pure: property-tested in HomeNoticeProperties.
 */
sealed interface HomeNotice {
    data class Health(val line: WallpaperHealth.Line) : HomeNotice

    data class MotionLost(val lostAt: Long) : HomeNotice

    data class OrphanPhotos(val count: Int) : HomeNotice

    data object MotionOffer : HomeNotice

    companion object {
        fun pick(
            health: WallpaperHealth.Line?,
            motionLostAt: Long,
            motionOn: Boolean,
            orphanPhotos: Int,
            motionOffered: Boolean,
            lastRotationAt: Long,
        ): HomeNotice? =
            when {
                health != null -> Health(health)
                motionLostAt > 0L && !motionOn -> MotionLost(motionLostAt)
                orphanPhotos > 0 -> OrphanPhotos(orphanPhotos)
                !motionOffered && !motionOn && lastRotationAt > 0L -> MotionOffer
                else -> null
            }
    }
}
