/*
 * 圆形按钮的边缘光（内部工具）。
 *
 * 🔴 2026-12-13（用户：「全部统一成渐进模糊和普通模糊，不要再留其他多余的实现」）：
 *   原宿主 `LiquidTopBarButton.kt` 已随 sonify 自写模糊一起删除（顶栏圆钮改用
 *   `MeloXChromeIconButton`）。但艺人页的「播放/关注」等圆形操作按钮仍要用这个
 *   描边工具 ⇒ 单独留下，⛔ 不要为了它把整份液态圆钮文件恢复回来。
 */
package com.lladlam.melox.ui.sonify.artist

import android.graphics.BlurMaskFilter
import android.graphics.Path
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

/** Uniform 边缘光的圆形等效实现。 */
internal fun Modifier.circleEdgeLight(
    color: Color,
    width: Dp,
    blurRadius: Dp,
): Modifier = drawWithContent {
    drawContent()
    if (color.alpha <= 0f || width <= 0.dp) return@drawWithContent
    val radius = size.minDimension / 2f
    val strokePx = ceil(width.toPx().coerceAtMost(radius)) * 2f
    val blurPx = blurRadius.toPx()
    val path = Path().apply { addCircle(center.x, center.y, radius, Path.Direction.CW) }
    drawIntoCanvas { canvas ->
        val paint = android.graphics.Paint().apply {
            this.color = color.toArgb()
            style = android.graphics.Paint.Style.STROKE
            strokeWidth = strokePx
            if (blurPx > 0f) {
                maskFilter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
            }
            xfermode = android.graphics.PorterDuffXfermode(
                if (color.red + color.green + color.blue < 1.5f) {
                    android.graphics.PorterDuff.Mode.SRC_OVER
                } else {
                    android.graphics.PorterDuff.Mode.ADD
                },
            )
        }
        canvas.save()
        canvas.nativeCanvas.clipPath(path)
        canvas.nativeCanvas.drawCircle(center.x, center.y, radius, paint)
        canvas.restore()
    }
}
