package com.lladlam.melox.platform.floating

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Handler
import android.os.IBinder
import android.os.Build
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.lladlam.melox.MainActivity
import com.lladlam.melox.R
import com.lladlam.melox.core.lyrics.LyricTimelineProcessor
import com.lladlam.melox.core.lyrics.LyricsDocument
import com.lladlam.melox.playback.MeloXPlaybackService
import com.lladlam.melox.playback.PlaybackTrackIdentity
import com.lladlam.melox.playback.ProviderPlaybackRuntime
import com.lladlam.melox.ui.player.MeloXProviderLyricsLoader
import com.lladlam.melox.ui.settings.MeloXSettingsPreferences
import com.lladlam.melox.ui.settings.MeloXSecondaryLyricMode
import java.util.concurrent.Executor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** System overlay renderer used while another app is in the foreground. */
class MeloXFloatingLyricsService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val mainExecutor = Executor { handler.post(it) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controller: MediaController? = null
    private var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    private var windowManager: WindowManager? = null
    private var overlay: View? = null
    private var primaryText: TextView? = null
    private var secondaryText: TextView? = null
    private var lyrics: LyricsDocument? = null
    private var lyricsMediaId: String? = null
    private var lyricsJob: Job? = null
    private var lastIndex = Int.MIN_VALUE
    private var anchorPositionMs = 0L
    private var anchorUptimeMs = 0L

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
            loadLyrics(mediaItem)
        }

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            anchorPositionMs = newPosition.positionMs
            anchorUptimeMs = android.os.SystemClock.uptimeMillis()
            handler.removeCallbacks(ticker)
            handler.post(ticker)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            controller?.currentPosition?.let { anchorPositionMs = it }
            anchorUptimeMs = android.os.SystemClock.uptimeMillis()
            handler.removeCallbacks(ticker)
            handler.post(ticker)
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            val wait = updateText()
            handler.postDelayed(this, wait)
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            stopSelf()
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
        createOverlay()
        connectPlayer()
        handler.post(ticker)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            MeloXSettingsPreferences.setBoolean(this, "floating_lyrics_enabled", false)
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun connectPlayer() {
        val future = MediaController.Builder(
            this,
            SessionToken(this, ComponentName(this, MeloXPlaybackService::class.java)),
        ).buildAsync()
        controllerFuture = future
        future.addListener({
            runCatching { future.get() }.onSuccess { player ->
                if (controllerFuture !== future) {
                    player.release()
                    return@onSuccess
                }
                controllerFuture = null
                controller = player
                player.addListener(listener)
                loadLyrics(player.currentMediaItem)
            }
        }, mainExecutor)
    }

    private fun loadLyrics(item: androidx.media3.common.MediaItem?) {
        val mediaId = item?.mediaId?.takeIf(String::isNotBlank)
        if (shouldClearLegacyNeteaseLyrics(mediaId)) {
            clearLyrics()
            return
        }
        if (mediaId == null || lyricsMediaId == mediaId) return
        lyricsMediaId = mediaId
        lyrics = null
        lastIndex = Int.MIN_VALUE
        primaryText?.text = getString(R.string.floating_lyrics_loading)
        secondaryText?.text = ""
        lyricsJob?.cancel()
        val metadata = item.mediaMetadata
        val durationMs = metadata.durationMs?.takeIf { it > 0L }
            ?: controller?.duration?.takeIf { it != androidx.media3.common.C.TIME_UNSET && it > 0L }
            ?: 0L
        lyricsJob = scope.launch {
            // Shares the in-app provider matching/cache, so every music source
            // gets the same lyrics instead of only NetEase IDs.
            ProviderPlaybackRuntime.initialize(this@MeloXFloatingLyricsService)
            val document = withContext(Dispatchers.IO) {
                runCatching {
                    MeloXProviderLyricsLoader.load(
                        context = this@MeloXFloatingLyricsService,
                        mediaId = mediaId,
                        title = metadata.title?.toString().orEmpty(),
                        artist = metadata.artist?.toString().orEmpty(),
                        album = metadata.albumTitle?.toString().orEmpty(),
                        artworkUrl = metadata.artworkUri?.toString(),
                        durationMs = durationMs,
                    )
                }.getOrNull()
            }
            if (lyricsMediaId == mediaId) lyrics = document
        }
    }

    private fun clearLyrics() {
        lyricsJob?.cancel()
        lyricsJob = null
        lyricsMediaId = null
        lyrics = null
        lastIndex = Int.MIN_VALUE
        primaryText?.text = ""
        secondaryText?.text = ""
    }

    private fun updateText(): Long {
        val player = controller ?: return 250L
        val document = lyrics ?: return 250L
        val advance = MeloXSettingsPreferences.int(this, "lyrics_advance_ms", 0).toLong()
        if (player.isPlaying) {
            anchorPositionMs = player.currentPosition
            anchorUptimeMs = android.os.SystemClock.uptimeMillis()
        }
        val position = if (player.isPlaying) {
            anchorPositionMs + (android.os.SystemClock.uptimeMillis() - anchorUptimeMs)
        } else {
            player.currentPosition
        } + advance
        val safePosition = position.coerceAtLeast(0L)
        val index = document.highlightedIndex(safePosition) ?: return 250L
        if (index != lastIndex) {
            lastIndex = index
            val line = document.lines.getOrNull(index)
            primaryText?.text = line?.text.orEmpty()
            val mode = runCatching {
                MeloXSecondaryLyricMode.valueOf(
                    MeloXSettingsPreferences.string(this, "floating_lyrics_secondary_mode", MeloXSecondaryLyricMode.Auto.name),
                )
            }.getOrDefault(MeloXSecondaryLyricMode.Auto)
            val translation = line?.translation.orEmpty()
            val romanization = line?.romanization.orEmpty()
            val nextLineText = document.lines.getOrNull(index + 1)?.text.orEmpty()
            secondaryText?.text = when (mode) {
                MeloXSecondaryLyricMode.Translation -> translation
                MeloXSecondaryLyricMode.Romanization -> romanization
                MeloXSecondaryLyricMode.NextLine -> nextLineText
                MeloXSecondaryLyricMode.Hidden -> ""
                MeloXSecondaryLyricMode.Auto -> when {
                    MeloXSettingsPreferences.boolean(this, "lyrics_translation", true) && translation.isNotBlank() -> translation
                    MeloXSettingsPreferences.boolean(this, "lyrics_romanization", false) && romanization.isNotBlank() -> romanization
                    else -> nextLineText
                }
            }
        }
        val nextLine = document.lines.getOrNull(index + 1)
        val nextEvent = nextLine?.timeMs
            ?: LyricTimelineProcessor.nextEventTimeMs(document, safePosition)
        return nextEvent?.minus(safePosition)?.coerceIn(16L, 500L) ?: 250L
    }

    private fun createOverlay() {
        val manager = getSystemService(WindowManager::class.java)
        windowManager = manager
        val density = resources.displayMetrics.density
        val highContrast = MeloXSettingsPreferences.boolean(this, "floating_lyrics_high_contrast", true)
        val fontSize = MeloXSettingsPreferences.int(this, "floating_lyrics_font_size", 18).coerceIn(14, 28)
        // Width in dp of the lyric bar (QQ Music parity). Default matches the historical 330dp.
        val widthDp = MeloXSettingsPreferences.int(this, "floating_lyrics_width", 330).coerceIn(200, 560)
        // Background opacity 0f..1f; 0 means "use the high-contrast preset" for back-compat.
        val bgAlphaPref = MeloXSettingsPreferences.float(this, "floating_lyrics_bg_alpha", 0f)
        val containerAlpha = if (bgAlphaPref > 0f) bgAlphaPref.coerceIn(0.05f, 1f) else 1f
        val baseBgColor = if (highContrast) Color.argb(205, 12, 12, 16) else Color.argb(125, 18, 18, 22)
        // "No background" mode: render bare lyric text with no rounded box or border —
        // the QQ-Music-style status-bar look (lyrics-only, overlaid directly on the bar).
        val noBackground = MeloXSettingsPreferences.boolean(this, "floating_lyrics_no_background", false)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            if (noBackground) {
                // Drop the box padding too so text hugs the bar edge; position is
                // controlled by the y-offset slider.
                setPadding((6 * density).toInt(), (2 * density).toInt(), (6 * density).toInt(), (2 * density).toInt())
            } else {
                setPadding((18 * density).toInt(), (10 * density).toInt(), (18 * density).toInt(), (10 * density).toInt())
            }
            background = if (noBackground) null else android.graphics.drawable.GradientDrawable().apply {
                val a = (Color.alpha(baseBgColor) * containerAlpha).toInt().coerceIn(0, 255)
                setColor(Color.argb(a, Color.red(baseBgColor), Color.green(baseBgColor), Color.blue(baseBgColor)))
                cornerRadius = 22 * density
                setStroke((1 * density).toInt(), Color.argb(75, 255, 255, 255))
            }
        }
        val primaryColor = readTextColor()
        val align = readAlignGravity()
        primaryText = TextView(this).apply {
            setTextColor(primaryColor)
            textSize = fontSize.toFloat()
            gravity = align
            maxLines = 2
            text = getString(R.string.floating_lyrics_title)
        }
        secondaryText = TextView(this).apply {
            setTextColor(deriveSecondaryColor(primaryColor))
            textSize = (fontSize * .68f).coerceAtLeast(10f)
            gravity = align
            maxLines = 1
        }
        container.addView(primaryText, LinearLayout.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT))
        container.addView(secondaryText, LinearLayout.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT).apply { topMargin = (3 * density).toInt() })
        val clickPause = MeloXSettingsPreferences.boolean(this, "floating_lyrics_click_pause", false)
        if (clickPause) {
            // Tap the lyric bar to toggle play/pause. Drag still works: makeDraggable only
            // consumes moves, and a tap without movement falls through to performClick.
            container.setOnClickListener { togglePlayback() }
        }
        val params = WindowManager.LayoutParams(
            (widthDp * density).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                // Let taps on the lyric row reach it while staying non-focusable.
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (18 * density).toInt()
            // Docking height below the status bar; user can still drag from here.
            y = (MeloXSettingsPreferences.float(this@MeloXFloatingLyricsService, "floating_lyrics_y_offset", 110f).coerceIn(0f, 400f).toInt() * density).toInt()
        }
        makeDraggable(container, params)
        manager.addView(container, params)
        overlay = container
    }

    /** Reads the user-selected lyric color as an ARGB int; falls back to white. */
    private fun readTextColor(): Int {
        val hex = MeloXSettingsPreferences.string(this, "floating_lyrics_text_color", "")
        if (hex.isBlank()) return Color.WHITE
        return runCatching { Color.parseColor(hex) }.getOrDefault(Color.WHITE)
    }

    /** Derives the secondary (translation/romanization) color from the primary by reducing alpha. */
    private fun deriveSecondaryColor(primary: Int): Int = Color.argb(
        (Color.alpha(primary) * 0.59f).toInt().coerceIn(0, 255),
        Color.red(primary),
        Color.green(primary),
        Color.blue(primary),
    )

    private fun readAlignGravity(): Int {
        return when (MeloXSettingsPreferences.string(this, "floating_lyrics_align", "center")) {
            "start" -> Gravity.START
            "end" -> Gravity.END
            else -> Gravity.CENTER
        }
    }

    private fun togglePlayback() {
        val player = controller ?: return
        runCatching { if (player.isPlaying) player.pause() else player.play() }
    }

    private fun makeDraggable(view: View, params: WindowManager.LayoutParams) {
        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (event.rawX - touchX).toInt()
                    params.y = startY + (event.rawY - touchY).toInt()
                    windowManager?.updateViewLayout(view, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    view.performClick()
                    true
                }
                else -> false
            }
        }
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.O)
    private fun createNotificationChannel() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.floating_lyrics_channel), NotificationManager.IMPORTANCE_LOW).apply {
                setSound(null, null)
                enableVibration(false)
            },
        )
    }

    private fun buildNotification(): android.app.Notification {
        val open = PendingIntent.getActivity(
            this,
            1801,
            Intent(this, MainActivity::class.java).apply {
                action = MainActivity.ACTION_OPEN_NOW_PLAYING
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this,
            1802,
            Intent(this, MeloXFloatingLyricsService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(getString(R.string.floating_lyrics_title))
            .setContentText(getString(R.string.floating_lyrics_showing))
            .setContentIntent(open)
            .addAction(0, getString(R.string.floating_lyrics_stop), stop)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        lyricsJob?.cancel()
        controllerFuture?.let(MediaController::releaseFuture)
        controllerFuture = null
        controller?.removeListener(listener)
        controller?.release()
        controller = null
        overlay?.let { runCatching { windowManager?.removeView(it) } }
        overlay = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "melox_floating_lyrics"
        const val NOTIFICATION_ID = 1800
        const val ACTION_STOP = "com.lladlam.melox.action.STOP_FLOATING_LYRICS"
    }
}

internal fun shouldClearLegacyNeteaseLyrics(mediaId: String?): Boolean =
    mediaId.isNullOrBlank() || PlaybackTrackIdentity.decode(mediaId) == null
