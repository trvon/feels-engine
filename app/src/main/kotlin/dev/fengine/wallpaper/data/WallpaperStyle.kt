package dev.fengine.wallpaper.data

/** Typography style for the dynamic clock drawn on Motion (Home) and the Screen saver. */
enum class ClockStyle {
    OFF,
    EDITORIAL,
    CLEAN,
    STACKED,
}

/** Where the dynamic clock and ambient line sit on the canvas. */
enum class ClockPlacement {
    /** Automatically picks the quietest, face-free zone on each photo. */
    AUTO,
    TOP,
    CENTER,
    BOTTOM,
}

/** Horizontal parallax overscan on Motion launcher swipes. */
enum class ParallaxStrength(val fraction: Float) {
    OFF(0f),
    SUBTLE(0.04f),
    STANDARD(0.08f),
    EXPRESSIVE(0.12f),
}

/** Soft blur applied on the Home screen only while keeping the Lock screen sharp. */
enum class HomeBlur(val radiusPx: Float) {
    OFF(0f),
    SOFT(18f),
    STRONG(36f),
}
