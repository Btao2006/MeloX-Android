package com.lladlam.melox.ui.settings

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.draw.clip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import com.lladlam.melox.core.plugin.PluginMarket

internal val PluginMarket.Entry.slug get() = source.value.removePrefix("plugin:org.melox.")
private data class Artwork(val top: Long, val bottom: Long, val caption: String)
private val art = mapOf(
    "bilibili" to Artwork(0xffff96bd, 0xffed497e, "视频原声与音乐"),
    "jellyfin" to Artwork(0xff423289, 0xff15132c, "私人媒体服务器"),
    "kugou" to Artwork(0xff47caff, 0xff1262ed, "歌曲、歌单与排行榜"),
    "kugou-lite" to Artwork(0xff6bead9, 0xff1674fb, "酷狗概念版曲库"),
    "kuwo" to Artwork(0xffffe873, 0xffffb600, "音乐搜索与歌词"),
    "local" to Artwork(0xffff7762, 0xffee174b, "设备上的音乐文件"),
    "netease" to Artwork(0xffff554d, 0xffd80722, "云音乐、歌单与推荐"),
    "qishui" to Artwork(0xff313b4a, 0xff090b12, "发现汽水音乐曲库"),
    "qqmusic" to Artwork(0xff60e5ab, 0xff00b574, "QQ 音乐曲库"),
    "spotify" to Artwork(0xff46eb83, 0xff19c761, "连接 Spotify 账号"),
    "youtube-music" to Artwork(0xffff4435, 0xffe30017, "搜索音乐目录"),
)
internal val PluginMarket.Entry.caption get() = art[slug]?.caption ?: note.ifBlank { "插件" }

@Composable
internal fun MarketArtwork(entry: PluginMarket.Entry, edge: Dp) {
    val preset = entry.icon.removePrefix("builtin:")
    if (entry.icon.startsWith("icons/")) {
        val bitmap by produceState<ImageBitmap?>(null, entry.icon) {
            value = null
            value = withContext(Dispatchers.IO) {
                try {
                    val bytes = PluginMarket.iconBytes(entry)
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    require(bounds.outMimeType == "image/png" && bounds.outWidth in 1..1024 &&
                        bounds.outWidth == bounds.outHeight)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { null }
            }
        }
        bitmap?.let {
            Image(it, null, Modifier.size(edge).clip(RoundedCornerShape(23)))
            return
        }
    }
    val colors = art[preset] ?: Artwork(0xff858bff, 0xff5548cc, "")
    Box(Modifier.size(edge).background(Brush.verticalGradient(listOf(Color(colors.top), Color(colors.bottom))),
        RoundedCornerShape(23)), contentAlignment = Alignment.Center) {
        val white = Color.White
        Canvas(Modifier.matchParentSize()) {
            withTransform({ scale(size.width / 100f, size.height / 100f, Offset.Zero) }) {
                val stroke = Stroke(6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                fun line(x: Int, y: Int, a: Int, b: Int, c: Color = white, w: Float = 6f) =
                    drawLine(c, Offset(x.toFloat(), y.toFloat()), Offset(a.toFloat(), b.toFloat()), w, StrokeCap.Round)
                fun note(c: Color) {
                    drawOval(c, Offset(24f, 57f), Size(29f, 22f))
                    line(49, 68, 49, 25, c, 8f)
                    line(49, 25, 71, 35, c, 10f)
                }
                when (preset) {
                    "bilibili" -> {
                        drawRoundRect(white, Offset(17f, 30f), Size(66f, 48f), CornerRadius(11f), style = stroke)
                        line(34, 20, 44, 30); line(66, 20, 56, 30)
                        line(36, 48, 36, 57); line(64, 48, 64, 57)
                    }
                    "jellyfin" -> for (k in listOf(1f, .4f)) {
                        val triangle = Path().apply { moveTo(50f, 55-36*k); lineTo(50+33*k, 55+21*k)
                            lineTo(50-33*k, 55+21*k); close() }
                        drawPath(triangle, Brush.linearGradient(listOf(Color(0xffdb78ff), Color.Cyan),
                            Offset(20f, 20f), Offset(80f, 80f)), style = stroke)
                    }
                    "spotify" -> for (i in 0..2) {
                        val y = 36f + i*16
                        val wave = Path().apply { moveTo(17f+i*4, y); quadraticTo(50f, y-12, 83f-i*4, y+5) }
                        drawPath(wave, Color(0xff101613), style = Stroke(9f-i, cap = StrokeCap.Round))
                    }
                    "youtube-music" -> {
                        drawCircle(white, 34f, Offset(50f, 50f), style = Stroke(4f))
                        drawPath(Path().apply { moveTo(41f, 32f); lineTo(69f, 50f); lineTo(41f, 68f); close() }, white)
                    }
                    "netease" -> {
                        drawArc(white, -70f, 326f, false, Offset(17f, 19f), Size(66f, 66f), style = stroke)
                        drawCircle(white, 14f, Offset(50f, 52f), style = stroke)
                        line(47, 39, 55, 16)
                    }
                    "qishui" -> listOf(16, 36, 58, 30, 46, 22).forEachIndexed { i,h ->
                        line(20+i*12, 50-h/2, 20+i*12, 50+h/2, if(i<3) Color.Cyan else Color(0xfffd578b), 8f)
                    }
                    "qqmusic" -> { drawCircle(Color(0xffffe654), 32f, Offset(49f, 52f)); note(white) }
                    "kuwo" -> { line(25, 29, 35, 70, Color.Black, 9f); line(35,70,50,43,Color.Black,9f)
                        line(50,43,65,70,Color.Black,9f); line(65,70,76,29,Color.Black,9f) }
                    "kugou", "kugou-lite" -> {
                        if (preset == "kugou") drawCircle(white, 37f, Offset(50f, 50f), style = Stroke(4f))
                        line(36, 28, 36, 72, w=9f); line(36, 53, 65, 28, w=9f); line(47, 45, 66, 72, w=9f)
                        if (preset == "kugou-lite") drawCircle(white, 6f, Offset(79f, 20f))
                    }
                    "local" -> note(white)
                    else -> {
                        val piece = Path().apply {
                            moveTo(24f, 28f)
                            lineTo(42f, 28f)
                            cubicTo(34f, 8f, 66f, 8f, 58f, 28f)
                            lineTo(76f, 28f)
                            lineTo(76f, 44f)
                            cubicTo(96f, 36f, 96f, 68f, 76f, 60f)
                            lineTo(76f, 78f)
                            lineTo(58f, 78f)
                            cubicTo(66f, 58f, 34f, 58f, 42f, 78f)
                            lineTo(24f, 78f)
                            lineTo(24f, 60f)
                            cubicTo(44f, 68f, 44f, 36f, 24f, 44f)
                            close()
                        }
                        drawPath(piece, white)
                    }
                }
            }
        }
    }
}
