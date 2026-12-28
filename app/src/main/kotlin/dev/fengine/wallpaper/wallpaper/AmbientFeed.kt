package dev.fengine.wallpaper.wallpaper

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.provider.CalendarContract
import android.text.format.DateFormat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.graphics.get
import java.util.Date
import kotlin.math.sqrt

/**
 * Local, offline ambient signals for the dynamic clock overlay:
 * - Next upcoming calendar event from local [CalendarContract] (opt-in READ_CALENDAR, no network).
 * - Local weather text pushed by user automations (Tasker / MacroDroid) via [WeatherReceiver].
 * - Per-band visual quietness scoring on the already-decoded inspection bitmap.
 */
object AmbientFeed {
    const val ACTION_UPDATE_WEATHER = "dev.fengine.wallpaper.UPDATE_WEATHER"
    const val EXTRA_TEMP = "temp"
    const val EXTRA_CONDITION = "condition"
    const val EXTRA_TTL_MINUTES = "ttl_minutes"

    private const val PREFS = "ambient_weather"
    private const val KEY_TEXT = "text"
    private const val KEY_EXPIRES = "expires_at"
    private const val KEY_BROADCAST_ENABLED = "broadcast_enabled"
    private const val DEFAULT_TTL_MINUTES = 180
    private const val MIN_TTL_MINUTES = 5
    private const val MAX_TTL_MINUTES = 12 * 60
    private const val MAX_WEATHER_LENGTH = 32
    private const val CALENDAR_HORIZON_MS = 12 * 3_600_000L
    private val WHITESPACE_AND_CONTROL = Regex("[\\p{Cntrl}\\s]+")

    fun hasCalendarPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Next non-all-day local calendar event within the next 12 hours, formatted as "Title h:mm", or
     * null when permission is absent or nothing is coming up.
     */
    fun nextCalendarEvent(context: Context, nowMs: Long = System.currentTimeMillis()): String? {
        if (!hasCalendarPermission(context)) return null
        return runCatching {
            val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
            ContentUris.appendId(builder, nowMs)
            ContentUris.appendId(builder, nowMs + CALENDAR_HORIZON_MS)
            val projection =
                arrayOf(
                    CalendarContract.Instances.TITLE,
                    CalendarContract.Instances.BEGIN,
                    CalendarContract.Instances.ALL_DAY,
                )
            context.contentResolver
                .query(
                    builder.build(),
                    projection,
                    "${CalendarContract.Instances.ALL_DAY} = 0",
                    null,
                    "${CalendarContract.Instances.BEGIN} ASC",
                )
                ?.use { c ->
                    while (c.moveToNext()) {
                        val title = c.getString(0)?.trim().orEmpty()
                        val begin = c.getLong(1)
                        if (title.isNotEmpty() && begin >= nowMs - 15 * 60_000L) {
                            val time = DateFormat.getTimeFormat(context).format(Date(begin))
                            return@runCatching "$title $time"
                        }
                    }
                    null
                }
        }
            .getOrNull()
    }

    /** Whether [WeatherReceiver] accepts local weather broadcasts (off by default). */
    fun isWeatherBroadcastEnabled(context: Context): Boolean =
        context
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_BROADCAST_ENABLED, false)

    /** Opt in or out of accepting local weather broadcasts via [WeatherReceiver]. */
    fun setWeatherBroadcastEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putBoolean(KEY_BROADCAST_ENABLED, enabled)
        }
    }

    /** Sanitizes and formats optional temperature and condition text for the ambient clock line. */
    fun sanitizeWeather(temp: String?, condition: String?): String {
        fun clean(raw: String?): String? =
            raw?.replace(WHITESPACE_AND_CONTROL, " ")?.trim()?.takeIf { it.isNotEmpty() }
        return listOfNotNull(clean(temp), clean(condition))
            .joinToString(" ")
            .take(MAX_WEATHER_LENGTH)
            .trimEnd()
    }

    /** Clamps a weather broadcast TTL in minutes to `[5, 720]`. */
    fun clampedTtlMinutes(ttlMinutes: Int): Int =
        ttlMinutes.coerceIn(MIN_TTL_MINUTES, MAX_TTL_MINUTES)

    /** Current local weather text from [WeatherReceiver], or null if unset or expired. */
    fun currentWeather(context: Context, nowMs: Long = System.currentTimeMillis()): String? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val expires = prefs.getLong(KEY_EXPIRES, 0L)
        if (expires <= nowMs) return null
        return prefs.getString(KEY_TEXT, null)?.takeIf { it.isNotBlank() }
    }

    fun saveWeather(
        context: Context,
        temp: String?,
        condition: String?,
        ttlMinutes: Int = DEFAULT_TTL_MINUTES,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val text = sanitizeWeather(temp, condition)
        val clampedTtl = clampedTtlMinutes(ttlMinutes)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            if (text.isEmpty()) {
                remove(KEY_TEXT)
                remove(KEY_EXPIRES)
            } else {
                putString(KEY_TEXT, text)
                putLong(KEY_EXPIRES, nowMs + clampedTtl * 60_000L)
            }
        }
    }

    /**
     * Scores TOP, CENTER, and BOTTOM horizontal bands of a small software [bitmap] for average
     * luminance, visual busyness (luminance standard deviation), and overlap with detected [faces].
     */
    fun scoreZones(bitmap: Bitmap, faces: ClockSafe.Box?): List<OverlayLayout.ZoneScore> {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return emptyList()
        val bands =
            listOf(
                Triple(OverlayLayout.Zone.TOP, 0.12f, 0.38f),
                Triple(OverlayLayout.Zone.CENTER, 0.38f, 0.64f),
                Triple(OverlayLayout.Zone.BOTTOM, 0.64f, 0.88f),
            )
        val stepX = (w / 24).coerceAtLeast(1)
        val stepY = (h / 36).coerceAtLeast(1)
        return bands.map { (zone, topF, botF) ->
            val y0 = (h * topF).toInt().coerceIn(0, h - 1)
            val y1 = (h * botF).toInt().coerceIn(y0 + 1, h)
            val x0 = (w * 0.10f).toInt().coerceIn(0, w - 1)
            val x1 = (w * 0.90f).toInt().coerceIn(x0 + 1, w)
            var sum = 0.0
            var sumSq = 0.0
            var n = 0
            var y = y0
            while (y < y1) {
                var x = x0
                while (x < x1) {
                    val lum = ClockLegibility.relativeLuminance(bitmap[x, y])
                    sum += lum
                    sumSq += lum * lum
                    n++
                    x += stepX
                }
                y += stepY
            }
            val mean = if (n > 0) sum / n else 0.5
            val variance = if (n > 0) (sumSq / n - mean * mean).coerceAtLeast(0.0) else 0.0
            val hasFace = faces != null && faces.bottom > topF && faces.top < botF
            OverlayLayout.ZoneScore(
                zone = zone,
                busyness = sqrt(variance),
                hasFace = hasFace,
                avgLuminance = mean,
            )
        }
    }
}

/**
 * Local broadcast receiver so user automations (Tasker, MacroDroid, shortcuts) can feed weather
 * text into the wallpaper without Feels Engine ever holding a network or location permission.
 */
class WeatherReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AmbientFeed.ACTION_UPDATE_WEATHER) return
        if (!AmbientFeed.isWeatherBroadcastEnabled(context)) return
        val temp = intent.getStringExtra(AmbientFeed.EXTRA_TEMP)
        val condition = intent.getStringExtra(AmbientFeed.EXTRA_CONDITION)
        val ttl = intent.getIntExtra(AmbientFeed.EXTRA_TTL_MINUTES, 180)
        AmbientFeed.saveWeather(context, temp, condition, ttl)
    }
}
