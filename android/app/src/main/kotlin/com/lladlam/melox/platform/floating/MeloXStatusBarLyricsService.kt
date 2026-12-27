package com.lladlam.melox.platform.floating

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.RenderEffect
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.Choreographer
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.lladlam.melox.MainActivity
import com.lladlam.melox.R
import com.lladlam.melox.core.lyrics.LyricsDocument
import com.lladlam.melox.core.lyrics.LyricTimingKind
import com.lladlam.melox.playback.MeloXPlaybackService
import com.lladlam.melox.playback.ProviderPlaybackRuntime
import com.lladlam.melox.ui.player.MeloXProviderLyricsLoader
import com.lladlam.melox.ui.settings.MeloXSettingsPreferences
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ArgbEvaluator
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import java.util.concurrent.Executor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * QQ-Music-style status bar lyrics overlay.
 *
 * Renders a single line of lyrics with per-syllable (逐字) color highlighting
 * when the active [LyricsDocument] carries authored syllable timing. Falls back
 * to whole-line display for line-only lyrics.
 *
 * Position, size, color, and transparency are read from preferences and applied
 * live via [OnSharedPreferenceChangeListener] — no restart required.
 */
class MeloXStatusBarLyricsService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val mainExecutor = Executor { handler.post(it) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controller: MediaController? = null
    private var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    private var windowManager: WindowManager? = null
    private var overlay: View? = null
    private var lyricText: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var lyrics: LyricsDocument? = null
    private var lyricsMediaId: String? = null
    private var lyricsJob: Job? = null
    private var lastIndex = Int.MIN_VALUE
    // Paused-state indicator: the song title we last rendered while the player
    // was paused. Kept separate from the lyric state so pausing shows the title
    // (a clear "what's paused" marker) without disturbing per-syllable rendering.
    private var lastPausedTitle: String? = null
    private var anchorPositionMs = 0L
    // Long-pause auto-hide: when playback stays paused past LONG_PAUSE_HIDE_MS the
    // overlay hides entirely; it is brought back on resume (see onIsPlayingChanged).
    private var pauseStartedUptime = 0L
    private var hiddenOnLongPause = false
    private var anchorUptimeMs = 0L
    private var currentAnimator: Animator? = null
    // ── 逐字动画流畅度（vsync + span 复用 + 渲染去重）──
    // Choreographer 驱动 vsync 对齐帧时钟：50ms postDelayed 与 vsync 不同步，
    // 实际 tick 抖动 40~90ms 是顿挫感的直接来源之一。改为帧回调，逐字时每帧刷新。
    private val choreographer = Choreographer.getInstance()
    private var frameSkip = 0
    // 复用同一个 SpannableString：每帧 new SpannableString + setText 触发整段
    // measure/layout（最贵路径）。复用同一对象只 setSpan ⇒ TextView 监听 span
    // 变化自动 invalidate（纯重绘），且省掉逐帧对象分配/ GC。
    private var cachedSpannable: SpannableString? = null
    private var cachedSpannableText: String? = null
    // 渲染去重键 = 「激活音节索引 × 1000 + ramp 进度分档」。颜色无实质变化就不 setText。
    private var lastRenderKey = Int.MIN_VALUE
    // Debounced on-screen clamp: see applyStyle(). Fires once the preference
    // stream goes quiet (drag ended) instead of fighting every drag tick.
    private val settleHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val settleRunnable = Runnable { keepOnScreen() }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
            loadLyrics(mediaItem)
        }

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            anchorPositionMs = newPosition.positionMs
            anchorUptimeMs = android.os.SystemClock.uptimeMillis()
            choreographer.removeFrameCallback(ticker)
            startTicker()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            controller?.currentPosition?.let { anchorPositionMs = it }
            anchorUptimeMs = android.os.SystemClock.uptimeMillis()
            if (isPlaying) {
                // Resumed: if a long pause hid the overlay, bring it back.
                if (hiddenOnLongPause) {
                    hiddenOnLongPause = false
                    lyricText?.visibility = View.VISIBLE
                }
                pauseStartedUptime = 0L
            } else {
                pauseStartedUptime = android.os.SystemClock.uptimeMillis()
            }
            choreographer.removeFrameCallback(ticker)
            startTicker()
        }
    }

    // vsync 对齐的帧时钟：wait<=16ms 时逐帧刷新（逐字 ramp 需要每帧插值），
    // 更长的 wait 通过跳帧实现。跳帧数 = wait/16.7 - 1，避免与 vsync 漂移。
    private val ticker = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (frameSkip > 0) {
                frameSkip--
                choreographer.postFrameCallback(this)
                return
            }
            val wait = updateText()
            val framesToSkip = ((wait / 16.67f) - 1f).toInt().coerceAtLeast(0)
            frameSkip = framesToSkip
            choreographer.postFrameCallback(this)
        }
    }

    private fun startTicker() {
        frameSkip = 0
        choreographer.removeFrameCallback(ticker)
        choreographer.postFrameCallback(ticker)
    }

    private fun stopTicker() {
        choreographer.removeFrameCallback(ticker)
        frameSkip = 0
    }

    /** Applies visual changes (color, size, alpha, position) without restarting the service. */
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null) return@OnSharedPreferenceChangeListener
        if (key in WATCHED_KEYS) {
            handler.post { applyStyle() }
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
        MeloXSettingsPreferences.rawPreferences(this).registerOnSharedPreferenceChangeListener(prefListener)
        startTicker()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            MeloXSettingsPreferences.setBoolean(this, "status_bar_lyrics_enabled", false)
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopTicker()
        settleHandler.removeCallbacks(settleRunnable)
        lyricsJob?.cancel()
        controllerFuture?.let(MediaController::releaseFuture)
        controllerFuture = null
        controller?.removeListener(listener)
        controller?.release()
        controller = null
        MeloXSettingsPreferences.rawPreferences(this).unregisterOnSharedPreferenceChangeListener(prefListener)
        overlay?.let { runCatching { windowManager?.removeView(it) } }
        overlay = null
        scope.cancel()
        super.onDestroy()
    }

    // ── Overlay creation ──────────────────────────────────────────────────────

    private fun createOverlay() {
        val manager = getSystemService(WindowManager::class.java)
        windowManager = manager

        lyricText = TextView(this).apply {
            maxLines = 1
            setSingleLine(true)
            typeface = Typeface.DEFAULT_BOLD
            text = getString(R.string.floating_lyrics_title)
            // Vertical breathing room so slide/spring transitions (±20dp translationY)
            // don't get clipped by the TextView's own bounds mid-flight. The window is
            // TRANSLUCENT so this padding is invisible; it just widens the drawable area.
            val pad = (24 * resources.displayMetrics.density).toInt()
            setPadding(0, pad, 0, pad)
        }

        layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                // Purely visual overlay: never consume touches, so everything behind
                // the lyric area stays clickable. (FLAG_NOT_TOUCH_MODAL alone only
                // passes through touches OUTSIDE the window; touches on the window
                // were swallowed, blocking clicks on content behind it.)
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        )

        applyStyle()
        manager.addView(lyricText, layoutParams)
        overlay = lyricText
    }

    /** Reads current preferences and applies them to the overlay view + layout params. */
    private fun applyStyle() {
        val view = lyricText ?: return
        val params = layoutParams ?: return
        val density = resources.displayMetrics.density
        val screenW = resources.displayMetrics.widthPixels

        val fontSize = MeloXSettingsPreferences.float(this, "status_bar_lyrics_font_size", 14f).coerceIn(10f, 30f)
        val widthDp = MeloXSettingsPreferences.float(this, "status_bar_lyrics_width", 0f).coerceIn(0f, 600f)
        val alpha = MeloXSettingsPreferences.float(this, "status_bar_lyrics_alpha", 1f).coerceIn(0.1f, 1f)
        val colorHex = MeloXSettingsPreferences.string(this, "status_bar_lyrics_color", "#FFE53935")
        val align = MeloXSettingsPreferences.string(this, "status_bar_lyrics_align", "center")
        // Do NOT clamp x/y here: during a live drag the stored offset may sit past
        // the slider range, and hard-clamping it per tick made the overlay jump
        // between clamped and raw positions. keepOnScreen() (debounced, see
        // applyStyle) is the single place that pulls the window back in bounds.
        val xDp = MeloXSettingsPreferences.float(this, "status_bar_lyrics_x", 0f)
        val yDp = MeloXSettingsPreferences.float(this, "status_bar_lyrics_y", 2f)

        view.textSize = fontSize
        view.alpha = alpha
        // Horizontal-only: CENTER (H+V) forced the text to the vertical middle of the
        // padded view, which made the vertical-position slider feel like it "snapped to
        // center". Centering just horizontally keeps vertical placement under y control.
        view.gravity = Gravity.CENTER_HORIZONTAL
        view.setTextColor(parseColorSafe(colorHex, DEFAULT_COLOR))
        // Fixed text width: this is what keeps the line-length stable across text
        // changes. A fixed-width WINDOW (tried earlier) filled the whole screen, which
        // left the horizontal offset no room to move and keepOnScreen clamped it back to
        // center. Instead we fix the TEXT width and let the window wrap to it, so the
        // window is only as wide as the line and the x offset slides it freely.
        view.width = if (widthDp > 0f) {
            (widthDp * density).toInt().coerceIn(1, screenW)
        } else {
            screenW
        }
        view.ellipsize = android.text.TextUtils.TruncateAt.END

        // Window wraps its (fixed-width) content. Because the text width is constant,
        // the window width is constant too, so a slide-up transition can't pick up a
        // horizontal component from re-measuring ("flew off diagonally") — while the x
        // offset still genuinely moves the window across the screen.
        params.width = WindowManager.LayoutParams.WRAP_CONTENT
        // Anchor the window itself (not just the text inside it). A wrap-content
        // window previously had its left edge pinned at x=0, which is why the
        // default looked left-aligned even though alignment was "center".
        params.gravity = when (align) {
            "start" -> Gravity.TOP or Gravity.START
            "end" -> Gravity.TOP or Gravity.END
            else -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
        }
        // x is an offset from the chosen anchor; positive always means "right"
        // (with END gravity a smaller x moves the window right, hence the sign flip).
        params.x = if (align == "end") -(xDp * density).toInt() else (xDp * density).toInt()
        // Negative offsets are allowed so the lyric can reach the display top
        // (status bar / camera-cutout area); [keepOnScreen] pins it to real bounds.
        params.y = (yDp * density).toInt()

        windowManager?.let { runCatching { it.updateViewLayout(view, params) } }

        // Defer the on-screen clamp until the gesture settles. Running it on every
        // preference tick fought the drag: `keepOnScreen` pushed the window back
        // inside while the stored offset was still out of range, and the next tick
        // shoved it out again → visible jitter at the edges. Debouncing means the
        // lyric follows the finger freely (can go off-edge) and only snaps back to
        // the display bounds ~one frame after the finger stops.
        settleHandler.removeCallbacks(settleRunnable)
        settleHandler.postDelayed(settleRunnable, SETTLE_DELAY_MS)
    }

    /**
     * Nudges the window back inside the display using screen coordinates. Runs
     * after layout because the window's real position is only known then; this
     * is what guarantees no setting can park the lyric completely off-screen,
     * while still allowing it to sit at the very top (over the status bar).
     */
    private fun keepOnScreen() {
        val view = lyricText ?: return
        val params = layoutParams ?: return
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        // Only pull the window back once MORE THAN HALF of it has left the screen. The
        // previous rule (any pixel past an edge) fought the vertical slider: combined
        // with the 24dp transition padding it kept y from ever reaching the display top.
        // Allowing half the window (the padding is transparent) to sit past an edge lets
        // the lyric reach y=0 / the status-bar area while still guaranteeing the visible
        // text can't be parked fully off-screen.
        val halfW = view.width / 2
        val halfH = view.height / 2
        var dx = 0
        var dy = 0
        if (location[0] + view.width < halfW) {
            dx = halfW - (location[0] + view.width)
        } else if (location[0] > screenW - halfW) {
            dx = (screenW - halfW) - location[0]
        }
        if (location[1] + view.height < halfH) {
            dy = halfH - (location[1] + view.height)
        } else if (location[1] > screenH - halfH) {
            dy = (screenH - halfH) - location[1]
        }
        if (dx == 0 && dy == 0) return
        params.x += dx
        params.y += dy
        // Deliberately do NOT persist the corrected offset. Writing it back used to
        // fight the sliders: keepOnScreen fired ~250ms after release, nudged x/y past a
        // half-off-screen edge, and the setFloat echoed into the slider as an unexpected
        // jump (e.g. vertical snapping to -60/-70). The clamp is purely visual — it keeps
        // the window on-screen for this session without rewriting the value the user
        // chose. The half-window rule above means we rarely clamp anyway (only when the
        // lyric would be more than half off-screen), so the stored value and the on-screen
        // position stay close for any sane slider range.
        windowManager?.let { runCatching { it.updateViewLayout(view, params) } }
    }

    // ── Player connection ─────────────────────────────────────────────────────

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
        if (mediaId == null || lyricsMediaId == mediaId) return
        lyricsMediaId = mediaId
        lyrics = null
        lastIndex = Int.MIN_VALUE
        lyricText?.text = getString(R.string.floating_lyrics_loading)
        lyricsJob?.cancel()
        val metadata = item.mediaMetadata
        val durationMs = metadata.durationMs?.takeIf { it > 0L }
            ?: controller?.duration?.takeIf { it != androidx.media3.common.C.TIME_UNSET && it > 0L }
            ?: 0L
        lyricsJob = scope.launch {
            ProviderPlaybackRuntime.initialize(this@MeloXStatusBarLyricsService)
            val document = withContext(Dispatchers.IO) {
                runCatching {
                    MeloXProviderLyricsLoader.load(
                        context = this@MeloXStatusBarLyricsService,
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

    // ── Per-frame lyric update ────────────────────────────────────────────────

    /**
     * Updates the lyric text and per-syllable highlighting.
     * Returns delay in ms before the next tick.
     */
    private fun updateText(): Long {
        val player = controller ?: return 250L
        // Paused: show the song title (歌名) as the "what's paused" indicator instead
        // of a frozen lyric line. Animate once per title change, then re-check coarsely
        // so the ticker doesn't re-render every frame while paused.
        if (!player.isPlaying) {
            // Long-pause auto-hide: once paused past the threshold, hide the overlay
            // completely (independent of the "show title while paused" toggle). It
            // reappears when playback resumes (see onIsPlayingChanged).
            val hideOnLongPause = MeloXSettingsPreferences.boolean(
                this, "status_bar_lyrics_hide_on_long_pause", true,
            )
            if (hideOnLongPause && !hiddenOnLongPause && pauseStartedUptime > 0L &&
                android.os.SystemClock.uptimeMillis() - pauseStartedUptime > LONG_PAUSE_HIDE_MS
            ) {
                hiddenOnLongPause = true
                lyricText?.visibility = View.GONE
            }
            // "暂停时显示歌名" toggle (QQ-Music style). ON = show the song title as
            // the paused indicator; OFF = keep the frozen lyric line as before.
            val showTitleOnPause =
                MeloXSettingsPreferences.boolean(this, "status_bar_lyrics_pause_title", true)
            if (showTitleOnPause) {
                val title = player.currentMediaItem?.mediaMetadata?.title
                    ?.toString()?.takeIf { it.isNotBlank() }
                if (title != lastPausedTitle) {
                    lastPausedTitle = title
                    lastIndex = Int.MIN_VALUE
                    if (title != null) {
                        animateTransition(title, true)
                    } else {
                        lyricText?.text = getString(R.string.floating_lyrics_title)
                    }
                }
                return 1000L
            }
            // Toggle OFF: fall through to the normal lyric path; the paused position is
            // frozen at currentPosition so the current lyric line stays visible.
            lastPausedTitle = null
        }
        lastPausedTitle = null
        val document = lyrics ?: return 250L
        val advance = MeloXSettingsPreferences.int(this, "lyrics_advance_ms", 0).toLong()
        val nowUptime = android.os.SystemClock.uptimeMillis()
        val rawCurrent = player.currentPosition
        if (player.isPlaying) {
            // 软校正：位置 = anchor + elapsed，绝不在 tick 内覆盖锚点。Media3 的
            // currentPosition 粗粒度更新（约 200-500ms/次），每帧都拿它当锚会让
            // elapsed 恒为 0 ⇒ 位置呈台阶跳变。只有估算值与实测偏差超过阈值时才重锚，
            // 既保留帧间平滑插值，又不累积漂移。
            val estimated = anchorPositionMs + (nowUptime - anchorUptimeMs)
            if (kotlin.math.abs(rawCurrent - estimated) > POSITION_SOFT_CORRECTION_MS) {
                anchorPositionMs = rawCurrent
                anchorUptimeMs = nowUptime
            }
        }
        val position = if (player.isPlaying) {
            anchorPositionMs + (nowUptime - anchorUptimeMs)
        } else {
            rawCurrent
        } + advance
        val safePosition = position.coerceAtLeast(0L)
        val index = document.highlightedIndex(safePosition) ?: return 250L

        val lineChanged = index != lastIndex
        // Direction-aware transitions: moving to the NEXT line slides the new line in
        // from below; stepping BACK to the previous line slides it in from above.
        // Without this, seeking backwards still animated "forward" (new line from
        // below), which read as a wrong-direction jump and looked clumsy.
        val goingForward = lineChanged && index > lastIndex
        if (lineChanged) {
            lastIndex = index
        }
        val line = document.lines.getOrNull(index) ?: return 250L
        val baseColor = parseColorSafe(
            MeloXSettingsPreferences.string(this, "status_bar_lyrics_color", "#FFE53935"),
            DEFAULT_COLOR,
        )
        val dimColor = Color.argb(
            (Color.alpha(baseColor) * 0.35f).toInt(),
            Color.red(baseColor),
            Color.green(baseColor),
            Color.blue(baseColor),
        )

        if (line.syllables.isNotEmpty() && line.timingKind == LyricTimingKind.Precise) {
            // Per-syllable (逐字) highlighting
            val spannable = buildSyllableSpannable(line.text, line.syllables, safePosition, baseColor, dimColor)
            if (lineChanged) {
                lastRenderKey = Int.MIN_VALUE
                animateTransition(spannable, goingForward)
            } else {
                // 渲染去重：spannable 对象被复用（见 buildSyllableSpannable），仅当
                // 内容真正变化时才赋给 TextView，避免无意义的 span 变更触发重绘。
                val key = syllableRenderKey(line.syllables, safePosition)
                if (lyricText?.text !== spannable || key != lastRenderKey) {
                    lyricText?.text = spannable
                    lastRenderKey = key
                }
            }
            // 逐字 tick 延迟（功耗控制）：ramp 期间逐帧平滑（16ms）；句内音节
            // 间隙 / 句末平段降频；暂停时粗轮询。见 syllableTickDelay。
            return syllableTickDelay(line.syllables, safePosition, document, index, player.isPlaying)
        } else {
            // Whole-line fallback
            if (lineChanged) {
                animateTransition(line.text, goingForward)
            } else {
                lyricText?.text = line.text
            }
            return nextLineDelay(document, index, safePosition)
        }
    }

    // ── Transition animations ─────────────────────────────────────────────────

    /**
     * Triggers the configured transition animation when the lyric line changes.
     * Reads the animation type from preferences and applies it to [lyricText].
     */
    private fun animateTransition(newText: CharSequence, goingForward: Boolean) {
        val view = lyricText ?: return
        val effect = MeloXSettingsPreferences.string(this, "status_bar_lyrics_transition", TRANSITION_FADE)
        currentAnimator?.cancel()
        currentAnimator = null
        // +1 = forward (new line enters from below), -1 = backward/previous line
        // (new line enters from above), so seeking backwards animates the right way.
        val dir = if (goingForward) 1f else -1f

        when (effect) {
            TRANSITION_NONE -> {
                view.text = newText
                view.alpha = 1f
                view.translationX = 0f
                view.translationY = 0f
                view.scaleX = 1f
                view.scaleY = 1f
            }
            // 统一一段式（AirLyrics 式）：旧句瞬间替换，新句从「透明+偏移」飞回
            // 静止位。位移/缩放/淡入全部走 animateTextIn，只动文字不动窗口。
            TRANSITION_FADE -> animateTextIn(view, newText, 0f, 0f, 1f, FADE_MS)
            TRANSITION_SLIDE_UP -> animateTextIn(view, newText, 0f, SLIDE_DISTANCE_DP * dir, 1f, SLIDE_MS)
            TRANSITION_SLIDE_DOWN -> animateTextIn(view, newText, 0f, -SLIDE_DISTANCE_DP * dir, 1f, SLIDE_MS)
            TRANSITION_SLIDE_LEFT -> animateTextIn(view, newText, SLIDE_DISTANCE_DP, 0f, 1f, SLIDE_MS)
            TRANSITION_SLIDE_RIGHT -> animateTextIn(view, newText, -SLIDE_DISTANCE_DP, 0f, 1f, SLIDE_MS)
            // 弹性上滑不再保留回弹：与 slide_up 相同的一段式 Decelerate。
            TRANSITION_SPRING_UP -> animateTextIn(view, newText, 0f, SLIDE_DISTANCE_DP * dir, 1f, SLIDE_MS)
            TRANSITION_SCALE_FADE -> animateTextIn(view, newText, 0f, 0f, SCALE_START, SCALE_FADE_MS)
            TRANSITION_BLUR -> animateBlur(view, newText)
            else -> {
                view.text = newText
            }
        }
    }

    /**
     * AirLyrics 一段式切换基元：旧句不播放退场动画，直接替换为 [newText]；新句从
     * 「透明 + 偏移（[startTxDp]/[startTyDp]）+ 缩放（[startScale]）」状态并发飞回
     * 静止位（alpha=1、偏移=0、scale=1），Decelerate 快进慢收。只动文字内容，
     * 不动窗口（背景/点击区域）。这是消除「旧句先退场→空帧→新句入场」两段式
     * 违和感的关键；[durationMs] 内完成，无回弹。
     */
    private fun animateTextIn(
        view: TextView,
        newText: CharSequence,
        startTxDp: Float,
        startTyDp: Float,
        startScale: Float,
        durationMs: Long,
    ) {
        val density = resources.displayMetrics.density
        view.text = newText
        view.translationX = startTxDp * density
        view.translationY = startTyDp * density
        view.scaleX = startScale
        view.scaleY = startScale
        view.alpha = 0f
        val set = AnimatorSet()
        set.playTogether(
            ObjectAnimator.ofFloat(view, "alpha", 0f, 1f),
            ObjectAnimator.ofFloat(view, "translationX", startTxDp * density, 0f),
            ObjectAnimator.ofFloat(view, "translationY", startTyDp * density, 0f),
            ObjectAnimator.ofFloat(view, "scaleX", startScale, 1f),
            ObjectAnimator.ofFloat(view, "scaleY", startScale, 1f),
        )
        set.duration = durationMs
        set.interpolator = DecelerateInterpolator()
        currentAnimator = set
        set.start()
    }

    /**
     * Blur transition: blurs out old text, sets new text, un-blurs.
     * Requires API 31 (S); falls back to [animateTextIn] (一段式 fade) on older
     * versions, since the two-stage [animateFade] was removed with the AirLyrics
     * one-stage unification.
     */
    private fun animateBlur(view: TextView, newText: CharSequence) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            animateTextIn(view, newText, 0f, 0f, 1f, FADE_MS)
            return
        }
        val blurOut = ValueAnimator.ofFloat(0f, 12f).apply {
            duration = 120
            addUpdateListener { anim ->
                val radius = anim.animatedValue as Float
                view.setRenderEffect(RenderEffect.createBlurEffect(radius, radius, android.graphics.Shader.TileMode.CLAMP))
            }
        }
        blurOut.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                view.text = newText
                val blurIn = ValueAnimator.ofFloat(12f, 0f).apply {
                    duration = 200
                    addUpdateListener { anim ->
                        val radius = anim.animatedValue as Float
                        view.setRenderEffect(RenderEffect.createBlurEffect(radius, radius, android.graphics.Shader.TileMode.CLAMP))
                    }
                }
                blurIn.addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        view.setRenderEffect(null)
                    }
                })
                blurIn.start()
                currentAnimator = blurIn
            }
        })
        blurOut.start()
        currentAnimator = blurOut
    }

    /**
     * Builds/updates a [SpannableString] where sung syllables are painted
     * [activeColor] and unsung ones [dimColor], with a per-syllable color ramp
     * so each character eases from dim to bright instead of snapping.
     *
     * The same [SpannableString] object is reused across ticks (keyed on the
     * line text): setSpan on a TextView-attached Spannable fires span-change
     * callbacks that make the TextView invalidate (pure redraw) without the full
     * measure/layout that a fresh setText would cost. This is the main reason
     * the previous per-tick `new SpannableString` allocation stuttered.
     */
    private fun buildSyllableSpannable(
        text: String,
        syllables: List<com.lladlam.melox.core.lyrics.LyricSyllable>,
        positionMs: Long,
        activeColor: Int,
        dimColor: Int,
    ): SpannableString {
        if (cachedSpannable == null || cachedSpannableText != text) {
            cachedSpannable = SpannableString(text)
            cachedSpannableText = text
        }
        val spannable = cachedSpannable!!
        // 清掉上一帧的颜色 span 再重建；spannable 长度不变（同一行文本），安全。
        for (existing in spannable.getSpans(0, spannable.length, ForegroundColorSpan::class.java)) {
            spannable.removeSpan(existing)
        }
        var searchFrom = 0
        for (syllable in syllables) {
            if (syllable.text.isEmpty()) continue
            val start = text.indexOf(syllable.text, searchFrom)
            if (start < 0) continue
            val end = start + syllable.text.length
            searchFrom = end

            val elapsed = positionMs - syllable.startTimeMs
            // Ramp 时长用真实音节时长（封顶 SYLLABLE_RAMP_MS）：快音节短促跟手、
            // 慢音节平滑，避免固定 150ms 造成「快歌唱不到就亮 / 慢歌滞后」。
            val syllableDuration = (syllable.endTimeMs - syllable.startTimeMs).coerceAtLeast(1L)
            val rampMs = syllableDuration.coerceAtMost(SYLLABLE_RAMP_MS)
            val color = when {
                elapsed < 0L -> dimColor
                elapsed < rampMs -> lerpColor(dimColor, activeColor, elapsed.toFloat() / rampMs)
                else -> activeColor
            }
            spannable.setSpan(
                ForegroundColorSpan(color),
                start,
                end,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        return spannable
    }

    /**
     * 渲染去重键：激活音节索引（第一个已开始、ramp 未结束的音节）× 100 + ramp
     * 进度分档。颜色无实质变化时返回相同键，调用方据此跳过 setText。
     */
    private fun syllableRenderKey(
        syllables: List<com.lladlam.melox.core.lyrics.LyricSyllable>,
        positionMs: Long,
    ): Int {
        var activeIndex = -1
        var rampFraction = 1f
        for ((i, syllable) in syllables.withIndex()) {
            if (syllable.text.isEmpty()) continue
            val elapsed = positionMs - syllable.startTimeMs
            if (elapsed < 0L) {
                // 第一个未唱的字：激活的是它（尚未点亮），进度 0。
                if (activeIndex == -1) {
                    activeIndex = i
                    rampFraction = 0f
                }
                break
            }
            val syllableDuration = (syllable.endTimeMs - syllable.startTimeMs).coerceAtLeast(1L)
            val rampMs = syllableDuration.coerceAtMost(SYLLABLE_RAMP_MS)
            activeIndex = i
            rampFraction = if (elapsed < rampMs) elapsed.toFloat() / rampMs else 1f
            if (elapsed < rampMs) break // 仍在当前字 ramp 窗口内
        }
        return activeIndex * 100 + (rampFraction * 20).toInt().coerceIn(0, 20)
    }

    /**
     * Blends two ARGB colors by [fraction] (0..1) using [ArgbEvaluator], which
     * interpolates each channel in a perceptually reasonable way. Clamped so an
     * out-of-range fraction can't produce an invalid color.
     */
    private fun lerpColor(from: Int, to: Int, fraction: Float): Int {
        val clamped = fraction.coerceIn(0f, 1f)
        // 复用单例：逐字 × 每帧都 new ArgbEvaluator 会造成分配/GC 抖动。
        return ARGB_EVALUATOR.evaluate(clamped, from, to) as Int
    }

    private fun nextLineDelay(document: LyricsDocument, index: Int, positionMs: Long): Long {
        val nextStart = document.lines.getOrNull(index + 1)?.timeMs
        return nextStart?.minus(positionMs)?.coerceIn(16L, 500L) ?: 250L
    }

    /**
     * 逐字 tick 延迟（功耗控制，不改视觉）。逐字高亮只在「音节 ramp 窗口」内
     * 需要每帧插值；其余时间颜色不变（渲染去重已挡住 setText），无需 60fps 驱动：
     * - 正在 ramp（有音节 elapsed ∈ [0, rampMs)）→ 16ms 逐帧平滑；
     * - 句内还有未唱音节 → 降到「下一个音节开始前」最多 [SYLLABLE_PLATEAU_TICK_MS]，
     *   保证在下个 ramp 起点前及时回到每帧（不跳过起色帧）；
     * - 句内全部唱完（已亮平段）→ [nextLineDelay]（句末到下一句，可数百 ms）；
     * - 暂停（position 冻结，颜色不变）→ 500ms 粗轮询（seek 时靠
     *   [onPositionDiscontinuity] 重置帧循环，不依赖这里的延迟）。
     */
    private fun syllableTickDelay(
        syllables: List<com.lladlam.melox.core.lyrics.LyricSyllable>,
        positionMs: Long,
        document: LyricsDocument,
        index: Int,
        isPlaying: Boolean,
    ): Long {
        if (!isPlaying) return PAUSED_TICK_MS
        var nextStartMs = Long.MAX_VALUE
        for (syllable in syllables) {
            if (syllable.text.isEmpty()) continue
            val elapsed = positionMs - syllable.startTimeMs
            val rampMs = (syllable.endTimeMs - syllable.startTimeMs)
                .coerceAtLeast(1L)
                .coerceAtMost(SYLLABLE_RAMP_MS)
            if (elapsed in 0L until rampMs) return 16L
            if (elapsed < 0L && syllable.startTimeMs < nextStartMs) {
                nextStartMs = syllable.startTimeMs
            }
        }
        if (nextStartMs != Long.MAX_VALUE) {
            return (nextStartMs - positionMs).coerceIn(16L, SYLLABLE_PLATEAU_TICK_MS)
        }
        return nextLineDelay(document, index, positionMs)
    }

    // ── Notification ──────────────────────────────────────────────────────────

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
            this, 1901,
            Intent(this, MainActivity::class.java).apply {
                action = MainActivity.ACTION_OPEN_NOW_PLAYING
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1902,
            Intent(this, MeloXStatusBarLyricsService::class.java).setAction(ACTION_STOP),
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

    // ── Helpers ───────────────────────────────────────────────────────────────

    private fun parseColorSafe(hex: String, fallback: Int): Int =
        runCatching { Color.parseColor(hex.trim()) }.getOrDefault(fallback)

    companion object {
        const val CHANNEL_ID = "melox_status_bar_lyrics"
        const val NOTIFICATION_ID = 1900
        const val ACTION_STOP = "com.lladlam.melox.action.STOP_STATUS_BAR_LYRICS"
        const val DEFAULT_COLOR = 0xFFE53935.toInt() // Material Red 600

        /**
         * 位置软校正阈值（ms）。tick 内位置 = anchor + elapsed，仅当 Media3 实测
         * currentPosition 与估算值偏差超过该阈值时才重锚，避免其粗粒度更新把
         * 位置拉成台阶跳变，同时防止锚点长期漂移。
         */
        const val POSITION_SOFT_CORRECTION_MS = 150L

        /** 复用的 [ArgbEvaluator]：逐字 × 每帧调用，避免每帧分配新实例触发 GC。 */
        private val ARGB_EVALUATOR = ArgbEvaluator()

        // ── AirLyrics 一段式切换 token（只动文字，无旧句退场，Decelerate）──
        /** 位移类切换的起点偏移（dp）。AirLyrics 8dp：小位移、克制、不夸张。 */
        const val SLIDE_DISTANCE_DP = 8f

        /** 位移类切换时长（ms）。AirLyrics 190ms：快进慢收，跟手不拖沓。 */
        const val SLIDE_MS = 190L

        /** 纯淡入时长（ms）。 */
        const val FADE_MS = 170L

        /** 缩放淡入时长（ms）。 */
        const val SCALE_FADE_MS = 180L

        /** 缩放淡入起点 scale（<1 表示从略小放大到位）。AirLyrics 0.96。 */
        const val SCALE_START = 0.96f

        /**
         * 句内「已亮/未亮平段」的最大 tick 间隔（ms）：逐字音节之间无 ramp 变化时
         * 不必 60fps 驱动，最多 [SYLLABLE_PLATEAU_TICK_MS] 检查一次，保证下个音节
         * ramp 起色前及时恢复每帧（不跳帧、不顿挫）。
         */
        const val SYLLABLE_PLATEAU_TICK_MS = 50L

        /** 暂停时的逐字粗轮询间隔（ms）：position 冻结、颜色不变，无需每帧。 */
        const val PAUSED_TICK_MS = 500L

        /**
         * Duration of the per-syllable dim→bright color ramp, in ms. A syllable
         * eases from [dimColor] to [activeColor] over this window after its
         * [com.lladlam.melox.core.lyrics.LyricSyllable.startTimeMs], removing the
         * hard snap that made 逐字 feel staccato. At the 50ms tick this spans ~3
         * frames, enough for a smooth ramp without smearing across words.
         */
        const val SYLLABLE_RAMP_MS = 150L

        /**
         * Pause duration (ms) past which the overlay auto-hides. "Long pause"
         * threshold: if playback stays paused this long, the status-bar lyric
         * disappears until playback resumes.
         */
        const val LONG_PAUSE_HIDE_MS = 10_000L

        /**
         * Quiet period (ms) after the last style-preference change before the
         * window is clamped back on-screen. Long enough to bridge a continuous
         * drag (so the lyric follows the finger without edge jitter), short
         * enough that the snap-back feels immediate on release.
         */
        const val SETTLE_DELAY_MS = 250L

        // Transition effect keys — stored in "status_bar_lyrics_transition"
        const val TRANSITION_NONE = "none"
        const val TRANSITION_FADE = "fade"
        const val TRANSITION_SLIDE_UP = "slide_up"
        const val TRANSITION_SLIDE_DOWN = "slide_down"
        const val TRANSITION_SLIDE_LEFT = "slide_left"
        const val TRANSITION_SLIDE_RIGHT = "slide_right"
        const val TRANSITION_SPRING_UP = "spring_up"
        const val TRANSITION_SCALE_FADE = "scale_fade"
        const val TRANSITION_BLUR = "blur"

        private val WATCHED_KEYS = setOf(
            "status_bar_lyrics_font_size",
            "status_bar_lyrics_width",
            "status_bar_lyrics_alpha",
            "status_bar_lyrics_color",
            "status_bar_lyrics_align",
            "status_bar_lyrics_x",
            "status_bar_lyrics_y",
            "status_bar_lyrics_transition",
            "status_bar_lyrics_pause_title",
            "status_bar_lyrics_hide_on_long_pause",
        )
    }
}
