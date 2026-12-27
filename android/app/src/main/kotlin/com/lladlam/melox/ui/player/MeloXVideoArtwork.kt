package com.lladlam.melox.ui.player

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import com.lladlam.melox.ui.player.sheet.LocalPlayerSheet
import kotlin.math.roundToInt

internal fun videoInset(aspect: Float): Float =
    if (aspect.isFinite() && aspect > 1f) (1f - 1f / aspect) * .5f else 0f

/** The time-based fade must never outlive a fast fling or a jump to thumbnail size. */
internal fun videoPresence(reveal: Float, openness: Float): Float {
    val t = ((openness - .55f) / .45f).coerceIn(0f, 1f)
    return minOf(reveal.coerceIn(0f, 1f), t * t * (3f - 2f * t))
}

internal fun videoReadyToShow(visible: Boolean, ready: Boolean, firstFrame: Boolean, aligned: Boolean) =
    visible && ready && firstFrame && aligned

/**
 * Only one decoder/TextureView. The resident artwork and the player-sheet flight draw
 * the same RenderNode. During exit, keep the paused node alive until reveal reaches zero.
 * Never read back video pixels or capture a window on the UI thread.
 */
internal class VideoArtworkFrame(
    val id: String,
    val url: String?,
    val texture: GraphicsLayer,
    val sharp: GraphicsLayer,
    val melt: GraphicsLayer,
    val aspect: () -> Float,
    val reveal: () -> Float,
) {
    var lastBlurPx = -1f
}

@Composable
internal fun Modifier.videoArtwork(
    id: String,
    url: String?,
    aspect: Float,
    reveal: () -> Float,
    pageOpenness: () -> Float,
): Modifier {
    val layers = LocalPlayerSheet.current
    val texture = rememberGraphicsLayer()
    val sharp = rememberGraphicsLayer()
    val melt = rememberGraphicsLayer()
    val ratio = rememberUpdatedState(aspect)
    val fade = rememberUpdatedState(reveal)
    val frame = remember(id, url, texture, sharp, melt) {
        VideoArtworkFrame(id, url, texture, sharp, melt, { ratio.value }, { fade.value() })
    }
    DisposableEffect(frame, layers) {
        layers?.videoFrame = frame
        onDispose { if (layers?.videoFrame === frame) layers?.videoFrame = null }
    }
    // Isolate the video draw invalidation from the cached full-page display list.
    return graphicsLayer().drawWithContent {
        texture.record { this@drawWithContent.drawContent() }
        val openness = minOf(pageOpenness(), layers?.motionProgress ?: 1f)
        drawVideoArtwork(frame, openness)
    }
}

/** Draw the same full-width 1:1 → native-aspect transition in both hosts. */
internal fun DrawScope.drawVideoArtwork(frame: VideoArtworkFrame, openness: Float) {
    val amount = videoPresence(frame.reveal(), openness)
    val aspect = frame.aspect()
    val source = frame.texture
    if (amount <= 0f || !aspect.isFinite() || aspect <= 0f || source.size.width <= 0 || source.size.height <= 0 ||
        size.width < 1f || size.height < 1f) return
    // The centre stays fixed. Grow the visible picture towards a square by cropping,
    // never by stretching the subject. At full reveal a wide video is edge-to-edge.
    val inset = videoInset(aspect) * amount
    val h = if (aspect > 1f) 1f - 2f * inset else 1f / aspect
    val w = if (aspect > 1f) h * aspect else 1f
    val left = (1f - w) / 2f
    val top = (1f - h) / 2f
    val sharp = frame.sharp
    if (inset > 0f) {
        val melt = frame.melt
        // Mirror exactly at the video edges. Use a small layer only for the Gaussian
        // extension; pre-S devices use a small filtered colour field instead.
        val limit = if (Build.VERSION.SDK_INT >= 31) 192 else 12
        val edge = size.width.roundToInt().coerceIn(1, limit)
        melt.clip = true
        melt.record(this, layoutDirection, IntSize(edge, edge)) {
            placeVideoLayer(source, left, top, w, h)
            placeVideoLayer(source, left, top, w, -h)
            placeVideoLayer(source, left, top + 2f * h, w, -h)
        }
        if (Build.VERSION.SDK_INT >= 31) {
            val radius = (MELT_BLUR_RADIUS.toPx() * edge / size.width).coerceIn(1f, 24f)
            if (radius != frame.lastBlurPx) {
                melt.renderEffect = android.graphics.RenderEffect.createBlurEffect(
                    radius, radius, android.graphics.Shader.TileMode.CLAMP,
                ).asComposeRenderEffect()
                frame.lastBlurPx = radius
            }
        }
        melt.alpha = amount
        placeVideoLayer(melt, 0f, 0f, 1f, 1f)
    }
    // DstIn affects the sharp picture only, not the mirror, artwork or page below.
    sharp.compositingStrategy = CompositingStrategy.Offscreen
    sharp.record(this, layoutDirection, source.size) {
        drawLayer(source)
        if (inset > 0f) drawCoverVerticalFade(amount)
    }
    sharp.alpha = amount
    clipRect { placeVideoLayer(sharp, left, top, w, h) }
}

private fun DrawScope.placeVideoLayer(layer: GraphicsLayer, x: Float, y: Float, w: Float, h: Float) {
    val width = size.width
    val height = size.height
    withTransform({
        translate(width * x, height * y)
        scale(width * w / layer.size.width, height * h / layer.size.height, Offset.Zero)
    }) { drawLayer(layer) }
}
