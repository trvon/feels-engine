package dev.fengine.wallpaper.screensaver

import android.animation.ValueAnimator
import android.app.UiModeManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.os.BatteryManager
import android.service.dreams.DreamService
import android.text.format.DateFormat
import android.util.Log
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.net.toUri
import dev.fengine.wallpaper.FengineApp
import dev.fengine.wallpaper.data.Backdrop
import dev.fengine.wallpaper.data.ClockPlacement
import dev.fengine.wallpaper.data.ClockStyle
import dev.fengine.wallpaper.data.Ledger
import dev.fengine.wallpaper.data.LedgerStore
import dev.fengine.wallpaper.data.PhotoFit
import dev.fengine.wallpaper.data.Screen
import dev.fengine.wallpaper.data.Screens
import dev.fengine.wallpaper.smart.Images
import dev.fengine.wallpaper.ui.Palette
import dev.fengine.wallpaper.wallpaper.AmbientFeed
import dev.fengine.wallpaper.wallpaper.ClockRenderer
import dev.fengine.wallpaper.wallpaper.LostPhotos
import dev.fengine.wallpaper.wallpaper.OverlayLayout
import dev.fengine.wallpaper.wallpaper.PhotoColors
import kotlin.random.Random
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Android's "Screen saver" playing a group: one photo at a time, cross-faded, with a slow Ken Burns
 * drift. The system shows it while the phone charges or docks, on whichever display is active; the
 * drift is recomputed on every layout so a fold mid-session just re-covers.
 *
 * Two ImageViews in MATRIX mode: the back one receives the next photo and fades in over the front
 * one, then they swap. Bitmaps are decoded off the main thread at the view's size.
 */
class GroupDreamService : DreamService() {
    // The dream shares the process with the live engine: a failure here must not end it.
    private val scope =
        CoroutineScope(
            SupervisorJob() +
                Dispatchers.Main.immediate +
                CoroutineExceptionHandler { _, e ->
                    Log.w(TAG, "screen saver failed; staying black", e)
                    runCatching { isScreenBright = false }
                }
        )
    private var player: Job? = null
    private lateinit var front: ImageView
    private lateinit var back: ImageView
    private lateinit var overlay: DreamOverlayView
    private var drift: ValueAnimator? = null
    private var tickRegistered = false
    private val timeTickReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (::overlay.isInitialized) overlay.invalidate()
            }
        }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        isScreenBright = true
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        front = ImageView(this).apply { scaleType = ImageView.ScaleType.MATRIX }
        back =
            ImageView(this).apply {
                scaleType = ImageView.ScaleType.MATRIX
                alpha = 0f
            }
        overlay = DreamOverlayView(this)
        root.addView(
            front,
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        )
        root.addView(
            back,
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        )
        root.addView(
            overlay,
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
        )
        setContentView(root)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        if (!tickRegistered) {
            runCatching {
                registerReceiver(timeTickReceiver, IntentFilter(Intent.ACTION_TIME_TICK))
                tickRegistered = true
            }
        }
        player = scope.launch { play() }
    }

    override fun onDreamingStopped() {
        if (tickRegistered) {
            runCatching { unregisterReceiver(timeTickReceiver) }
            tickRegistered = false
        }
        player?.cancel()
        player = null
        drift?.cancel()
        drift = null
        super.onDreamingStopped()
    }

    override fun onDetachedFromWindow() {
        drift?.cancel()
        drift = null
        still?.let { stillView?.removeOnLayoutChangeListener(it) }
        still = null
        stillView = null
        scope.cancel()
        super.onDetachedFromWindow()
    }

    private suspend fun play() {
        val settings = (application as FengineApp).settings.read()
        val group = Screens.effective(settings, Screen.SCREEN_SAVER)
        val photos = group?.rotation.orEmpty()
        val carMode =
            (getSystemService(UI_MODE_SERVICE) as UiModeManager).currentModeType ==
                Configuration.UI_MODE_TYPE_CAR
        val plugged =
            registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val verdict =
            DreamGate.decide(carMode, plugged, settings.dreamWirelessOnly, photos.isNotEmpty())
        withContext(Dispatchers.IO) {
            val store = LedgerStore(this@GroupDreamService)
            val now = System.currentTimeMillis()
            if (Ledger.shouldRecordScreenSaver(store.lastScreenSaver(), verdict.name, plugged, now))
                store.record(Ledger.Event.ScreenSaver(verdict.name, plugged), now)
        }
        val now = android.os.SystemClock.elapsedRealtime()
        when (DreamGate.show(verdict, lastVetoAt, now)) {
            DreamGate.Show.PHOTOS -> Unit
            DreamGate.Show.END -> {
                // Stock Android then sleeps as if there were no screen saver.
                lastVetoAt = now
                Log.i(TAG, "not playing: $verdict (plugged=$plugged); ending")
                finish()
                return
            }
            DreamGate.Show.BLACK -> {
                // Restarted within a minute: this phone restarts ended screen savers. Black at
                // minimum backlight (OLED pixels off) until touch or unplug, without a loop.
                lastVetoAt = now
                Log.i(TAG, "not playing: $verdict (plugged=$plugged); restarted, staying black")
                isScreenBright = false
                runCatching {
                    window?.let { w ->
                        w.attributes =
                            w.attributes.apply {
                                screenBrightness =
                                    android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_OFF
                            }
                    }
                }
                return
            }
        }
        val order = DreamPlan.order(photos, settings.shuffle, group!!.cursor, System.nanoTime())
        Log.i(TAG, "playing ${group.name}: ${order.size} photos")
        var i = 0
        var failedInARow = 0
        while (scope.isActive) {
            // Every photo failed (grants gone, files deleted): stop decoding, stay black.
            if (failedInARow >= order.size) {
                Log.w(TAG, "no photo could be decoded; staying black")
                isScreenBright = false
                return
            }
            val uri = order[i % order.size]
            i++
            val edge = maxOf(front.width, front.height).coerceAtLeast(1080)
            val bitmap =
                withContext(Dispatchers.IO) {
                    runCatching { Images.decode(this@GroupDreamService, uri.toUri(), edge) }
                        .onFailure { e ->
                            Log.w(TAG, "decode failed: ${e.javaClass.simpleName}")
                            // Gone for good: set aside and logged, as the static path does.
                            if (LostPhotos.isLost(e))
                                LostPhotos.report(
                                    application as FengineApp,
                                    uri,
                                    Ledger.Source.DREAM,
                                    e,
                                )
                        }
                        .getOrNull()
                }
            if (bitmap == null) {
                failedInARow++
                delay(DreamPlan.FADE_MS)
                continue
            }
            failedInARow = 0
            val whole = settings.photoFit == PhotoFit.WHOLE
            val needZones = settings.clockStyle != ClockStyle.OFF
            val inspection =
                if ((whole && settings.backdrop == Backdrop.PHOTO) || needZones) {
                    withContext(Dispatchers.IO) {
                        PhotoColors.inspect(
                            this@GroupDreamService,
                            uri,
                            needFaces = false,
                            needZones = needZones,
                        )
                    }
                } else null
            val backdrop =
                if (whole && settings.backdrop == Backdrop.PHOTO) {
                    inspection?.colors?.let { Palette.backdrop(it.primaryColor.toArgb()) }
                        ?: Color.BLACK
                } else Color.BLACK
            val eventText =
                if (needZones && settings.showCalendarEvent) {
                    withContext(Dispatchers.IO) {
                        AmbientFeed.nextCalendarEvent(this@GroupDreamService)
                    }
                } else null
            val weatherText =
                if (needZones) AmbientFeed.currentWeather(this@GroupDreamService) else null
            overlay.update(
                style = settings.clockStyle,
                placement = settings.clockPlacement,
                zones = inspection?.zones.orEmpty(),
                accentArgb = inspection?.colors?.primaryColor?.toArgb(),
                eventText = eventText,
                weatherText = weatherText,
                atmosphere = settings.atmosphere,
                legibilityScrim = settings.legibilityScrim,
            )
            show(bitmap, whole, backdrop)
            delay(DreamPlan.PHOTO_MS)
        }
    }

    private fun isReducedMotion(): Boolean = runCatching {
        android.provider.Settings.Global.getFloat(
            contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) == 0f
    }
        .getOrDefault(false)

    /** Fade [bitmap] in over the current photo and start its drift; the old bitmap is released. */
    private fun show(bitmap: Bitmap, whole: Boolean = false, backdrop: Int = Color.BLACK) {
        val old = front.drawable
        back.setImageBitmap(bitmap)
        // An opaque backdrop on the incoming view, so its fade covers the old photo's borders too.
        back.setBackgroundColor(if (whole) backdrop else Color.TRANSPARENT)
        val reduced = isReducedMotion()
        startDrift(back, bitmap, whole, reduced)
        val finishSwap: () -> Unit = {
            // Swap roles: what was back is now front; the previous front becomes the empty
            // back.
            val f = front
            front = back
            back = f
            back.alpha = 0f
            back.setImageDrawable(null)
            (old as? android.graphics.drawable.BitmapDrawable)?.bitmap?.recycle()
        }
        if (reduced) {
            back.animate().cancel()
            back.alpha = 1f
            finishSwap()
        } else {
            back
                .animate()
                .alpha(1f)
                .setDuration(DreamPlan.FADE_MS)
                .withEndAction(finishSwap)
                .start()
        }
    }

    private var still: android.view.View.OnLayoutChangeListener? = null
    private var stillView: ImageView? = null

    private fun startDrift(
        view: ImageView,
        bitmap: Bitmap,
        whole: Boolean = false,
        reducedMotion: Boolean = false,
    ) {
        drift?.cancel()
        drift = null
        still?.let { stillView?.removeOnLayoutChangeListener(it) }
        still = null
        val rnd = Random(System.nanoTime())
        val from =
            if (reducedMotion) KenBurns.Focal(0.5f, 0.5f)
            else KenBurns.Focal(0.3f + rnd.nextFloat() * 0.4f, 0.3f + rnd.nextFloat() * 0.4f)
        val to =
            if (reducedMotion) KenBurns.Focal(0.5f, 0.5f)
            else KenBurns.Focal(0.3f + rnd.nextFloat() * 0.4f, 0.3f + rnd.nextFloat() * 0.4f)
        val zoomFrom = if (reducedMotion) 1f else DreamPlan.ZOOM_FROM
        val zoomTo = if (reducedMotion) 1f else DreamPlan.ZOOM_TO
        val matrix = Matrix()
        fun place(t: Float) {
            val w = view.width
            val h = view.height
            if (w == 0 || h == 0 || bitmap.isRecycled) return
            val f =
                KenBurns.frame(
                    bitmap.width,
                    bitmap.height,
                    w,
                    h,
                    t,
                    zoomFrom,
                    zoomTo,
                    from,
                    to,
                    whole = whole,
                )
            matrix.reset()
            matrix.postScale(f.scale, f.scale)
            matrix.postTranslate(f.dx, f.dy)
            view.imageMatrix = matrix
        }
        if (whole || reducedMotion) {
            // A whole photo (or reduced motion) does not drift: place it once, and again when the
            // layout changes (a fold mid-session), instead of 60 identical frames a second.
            val l =
                android.view.View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> place(0f) }
            view.addOnLayoutChangeListener(l)
            still = l
            stillView = view
            place(0f)
            view.post { place(0f) }
            return
        }
        drift =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = DreamPlan.PHOTO_MS + DreamPlan.FADE_MS
                interpolator = LinearInterpolator()
                addUpdateListener { a -> place(a.animatedValue as Float) }
                start()
            }
    }

    companion object {
        const val TAG = "GroupDreamService"

        /** Last vetoed start in this process (elapsedRealtime), to spot a restarting phone. */
        @Volatile private var lastVetoAt: Long? = null
    }

    private class DreamOverlayView(context: Context) : View(context) {
        private var style: ClockStyle = ClockStyle.OFF
        private var placement: ClockPlacement = ClockPlacement.AUTO
        private var zones: List<OverlayLayout.ZoneScore> = emptyList()
        private var accentArgb: Int? = null
        private var eventText: String? = null
        private var weatherText: String? = null
        private var atmosphere: Boolean = false
        private var legibilityScrim: Boolean = false

        fun update(
            style: ClockStyle,
            placement: ClockPlacement,
            zones: List<OverlayLayout.ZoneScore>,
            accentArgb: Int?,
            eventText: String?,
            weatherText: String?,
            atmosphere: Boolean,
            legibilityScrim: Boolean,
        ) {
            this.style = style
            this.placement = placement
            this.zones = zones
            this.accentArgb = accentArgb
            this.eventText = eventText
            this.weatherText = weatherText
            this.atmosphere = atmosphere
            this.legibilityScrim = legibilityScrim
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val darkMode =
                (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                    Configuration.UI_MODE_NIGHT_YES
            ClockRenderer.drawAtmosphereAndScrim(
                canvas,
                width,
                height,
                atmosphere = atmosphere,
                legibilityScrim = legibilityScrim,
                darkMode = darkMode,
            )
            if (style == ClockStyle.OFF) return
            val zone = OverlayLayout.chooseZone(placement, zones)
            val score = zones.firstOrNull { it.zone == zone }
            val colors =
                OverlayLayout.colors(
                    score?.avgLuminance ?: 0.3,
                    score?.busyness ?: 0.15,
                    accentArgb,
                )
            ClockRenderer.drawClockOverlay(
                canvas,
                width,
                height,
                style,
                zone,
                colors,
                eventText = eventText,
                weatherText = weatherText,
                parallaxDx = 0f,
                is24Hour = DateFormat.is24HourFormat(context),
            )
        }
    }
}
