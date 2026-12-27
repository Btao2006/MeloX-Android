package com.lladlam.melox.ui.glass

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import io.github.neoruaa.glasmio.glass.render.Backdrop
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * 播放页**整窗像素快照**（源窗口内拍平），供 Popup 里的玻璃弹层采样。
 *
 * 🔴🔴 2026-12-15 真机实证（决定性）：
 *   播放页的整屏录制层（`LayerBackdrop`，Popup 里用 `drawLayer` 重放）**只带出矢量内容**
 *   —— 状态栏文字、歌名、进度条、按钮、音量条都在；而**封面图**与**背景流光/模糊层**
 *   完全是透明的（品红探针打底后那块区域整片露品红）。
 *   玻璃采到的就是这张「几乎全透明的空图层」⇒ 材质只能输出一块中性灰，
 *   与页面颜色完全无关（换封面、换背景色，面板灰值不动 118±3）。
 *
 *   成因：跨窗口重放 display list 时，图内嵌套的 GraphicsLayer / RenderEffect
 *   （封面圆角层、背景 blur 层）不跟着出来。库自己也认这件事——`SharedGlassBackdrop`
 *   的注释写着「instead of replaying the display list (including nested blur and
 *   navigation layers)」，而它真正的拍平手段 `rememberDetachedSharedGlassBackdrop`
 *   → `HardwareBufferRenderer` **要求 SDK ≥ 34**；本机是 33 ⇒ 库这条兜底直接 return。
 *
 *   ⇒ 自己拍平：在**源窗口**用 `PixelCopy` 取整窗像素（封面、模糊、渐变全在里面），
 *     再当背板 1:1 画进弹窗的玻璃局部坐标里。这样材质吃到的是真实页面，
 *     折射/通透才有东西可折。
 */
internal val LocalPlayerGlassSnapshot = staticCompositionLocalOf<PlayerGlassFeed?> { null }

internal data class GlassFrame(val image: ImageBitmap, val size: IntSize, val origin: Offset)

/** One producer per source window. Invalidate glass draws, not the entire player composition. */
internal class PlayerGlassFeed {
    private val listeners = mutableSetOf<() -> Unit>()
    private val current = mutableStateOf<GlassFrame?>(null)
    private val ready = androidx.compose.runtime.derivedStateOf { current.value != null }
    val available get() = ready.value
    val frame get() = current.value
    fun publish(frame: GlassFrame?) {
        current.value = frame
        listeners.toList().forEach { it() }
    }
    fun observe(observer: () -> Unit): () -> Unit {
        listeners += observer
        return { listeners -= observer }
    }
}

@Composable
internal fun rememberPlayerGlassFeed(active: Boolean): PlayerGlassFeed {
    val view = LocalView.current
    val feed = remember(view) { PlayerGlassFeed() }
    val foreground = com.lladlam.melox.MeloXAppVisibility.isForeground
    LaunchedEffect(feed, active, foreground) {
        if (!foreground || android.os.Build.VERSION.SDK_INT < 26) {
            feed.publish(null)
            return@LaunchedEffect
        }
        if (active) {
            // Only actual glass popups may trigger a readback; ordinary taps and swipes never do.
            val started = android.os.SystemClock.uptimeMillis()
            while (true) {
                capturePlayerGlassSnapshot(view)?.let(feed::publish)
                // Keep the morph responsive, then reduce readback traffic on a stationary menu.
                delay(if (android.os.SystemClock.uptimeMillis() - started < 700L) 64L else 200L)
            }
        } else if (feed.available) {
            delay(480L) // Keep the last good frame through the closing morph.
            feed.publish(null)
        }
    }
    return feed
}

/** Never start a cross-window morph on an empty texture; bound the wait on unsupported windows. */
@Composable
internal fun playerGlassReady(visible: Boolean, feed: PlayerGlassFeed? = LocalPlayerGlassSnapshot.current): Boolean {
    if (!visible || feed == null || android.os.Build.VERSION.SDK_INT < 26) return visible
    val fallback = remember(feed) { mutableStateOf(false) }
    val ready = feed.available
    LaunchedEffect(feed, ready) {
        if (!ready) { delay(80L); fallback.value = true }
    }
    return ready || fallback.value
}

@Composable
internal fun rememberPlayerSnapshotBackdrop(feed: PlayerGlassFeed? = LocalPlayerGlassSnapshot.current): Backdrop? {
    if (feed == null || !feed.available) return null
    return remember(feed) { MeloXSnapshotBackdrop(feed) }
}

private class MeloXSnapshotBackdrop(private val feed: PlayerGlassFeed) : Backdrop {
    override val isCoordinatesDependent: Boolean get() = true
    override fun observeSourceChanges(observer: () -> Unit) = feed.observe(observer)
    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
    ) {
        val frame = feed.frame ?: return
        val glass = coordinates?.takeIf { it.isAttached } ?: return
        val delta = frame.origin - glass.localToScreen(Offset.Zero)
        if (!delta.x.isFinite() || !delta.y.isFinite()) return
        drawImage(frame.image, dstOffset = IntOffset(delta.x.roundToInt(), delta.y.roundToInt()), dstSize = frame.size)
    }
}

@androidx.annotation.RequiresApi(26)
private suspend fun capturePlayerGlassSnapshot(view: View): GlassFrame? {
    val window = view.findWindow() ?: return null
    val source = window.decorView
    val width = source.width
    val height = source.height
    if (!source.isAttachedToWindow || width <= 0 || height <= 0) return null
    val location = IntArray(2).also(source::getLocationOnScreen)
    // Blur/refraction does not need a full-resolution screen readback. Bound either orientation.
    val scale = minOf(1f, 768f / maxOf(width, height))
    val bitmap = Bitmap.createBitmap((width * scale).roundToInt().coerceAtLeast(1),
        (height * scale).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val ok = suspendCancellableCoroutine { cont ->
        try {
            PixelCopy.request(window, bitmap, { result ->
                if (cont.isActive) cont.resume(result == PixelCopy.SUCCESS) else bitmap.recycle()
            }, Handler(Looper.getMainLooper()))
        } catch (_: IllegalArgumentException) {
            cont.resume(false) // Detached or not yet drawn.
        }
    }
    if (!ok) { bitmap.recycle(); return null }
    return GlassFrame(bitmap.asImageBitmap(), IntSize(width, height), Offset(location[0].toFloat(), location[1].toFloat()))
}

private fun View.findWindow(): Window? {
    var context: Context? = this.context
    while (context is ContextWrapper) {
        if (context is Activity) return context.window
        context = context.baseContext
    }
    return null
}
