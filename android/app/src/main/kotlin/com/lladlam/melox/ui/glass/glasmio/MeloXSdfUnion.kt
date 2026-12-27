package com.lladlam.melox.ui.glass.glasmio

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * 三体 SDF 融球联合轮廓（2026-11-12，方案 B2a：「迷你栏 + 两圆」融成一层）。
 *
 * 数学 1:1 移植自 glasmio `RoundedMenuField`（CASDF 连续圆角采样）与
 * `NavigationNativeUnion`（逐对 smin 融合 + 二分求根 + 细分扫描线），
 * 但只保留「轮廓 Path」这一段 —— 不碰它的材质/折射（那些仍需官方 surface）。
 *
 * 用途：`MeloXContactBridge` 从「逐对 liquidContactShape + 矩形补丁」升级为
 * 「nav / mini / search 三颗胶囊进同一个 SDF 场，输出一条平滑融球轮廓」。
 * 这条轮廓就是官方底栏那套「靠近时液滴连体」的纯 Kotlin 近似，与官方同一数学。
 */

/** CASDF 连续圆角采样器（1:1 from LiquidMenuContour.kt:508 RoundedMenuField）。 */
internal class MeloXSdfElement(
    private val bounds: Rect,
    private val radii: Offset,
    private val normalMix: Float = 0f,
) {
    private val centerX = bounds.center.x
    private val centerY = bounds.center.y
    private val radiusX = radii.x.coerceAtLeast(0.01f)
    private val radiusY = radii.y.coerceAtLeast(0.01f)
    private val radius = min(radiusX, radiusY)
    private val inverseAxisX = radius / radiusX
    private val inverseAxisY = radius / radiusY
    private val halfWidth = bounds.width / 2f * inverseAxisX
    private val halfHeight = bounds.height / 2f * inverseAxisY
    private val expandedRadius = radius * CornerExpansion
    private val curvatureX = (2.8915570351735034f - 1.4457785175867517f * (halfWidth * 2f) / expandedRadius).coerceIn(0f, 1f)
    private val curvatureY = (2.8915570351735034f - 1.4457785175867517f * (halfHeight * 2f) / expandedRadius).coerceIn(0f, 1f)
    private val baseRadius = radius * (CornerExpansion - CornerAdjustment * max(curvatureX, curvatureY))
    private val circular = curvatureX == 1f && curvatureY == 1f

    fun distance(x: Float, y: Float): Float {
        val qx = abs((x - centerX) * inverseAxisX) - halfWidth
        val qy = abs((y - centerY) * inverseAxisY) - halfHeight
        val circularX = qx + baseRadius
        val circularY = qy + baseRadius
        val interior = min(max(circularX, circularY), 0f)
        if (circular) {
            val dx = max(circularX, 0f)
            val dy = max(circularY, 0f)
            return interior + sqrt(dx * dx + dy * dy) - radius
        }
        val ux = (qx + expandedRadius) / expandedRadius
        val uy = (qy + expandedRadius) / expandedRadius
        val zx = max(ux, 0f)
        val zy = max(uy, 0f)
        val maximum = max(zx, zy)
        val t = if (maximum > 0f) min(zx, zy) / maximum else 0f
        val length = sqrt(zx * zx + zy * zy)
        val polynomial = ((((-0.9260540008544922f * t + 3.1560099124908447f) * t -
            3.6412200927734375f) * t + 1.268030047416687f) * t + 0.2685309946537018f) * t * t
        val continuous = length + 1f - 1f / (1f - polynomial * min(length, 1f))
        val ax = max(CornerExpansion * ux - CornerAdjustment, 0f)
        val ay = max(CornerExpansion * uy - CornerAdjustment, 0f)
        val correction = 0.3458344340324402f - continuous + 0.6541655659675598f * sqrt(ax * ax + ay * ay)
        val weight = ((if (zx < zy) 1f else -1f) * (t - 1f) + 0.5f).coerceIn(0f, 1f)
        val corner = continuous - 1f + correction * (curvatureX + (curvatureY - curvatureX) * weight)
        return interior + expandedRadius * corner
    }

    fun gradient(x: Float, y: Float): Offset {
        val localX = (x - centerX) * inverseAxisX
        val localY = (y - centerY) * inverseAxisY
        val qx = abs(localX) - halfWidth + baseRadius
        val qy = abs(localY) - halfHeight + baseRadius
        var nx = max(qx, 0f)
        var ny = max(qy, 0f)
        val cornerLength = sqrt(nx * nx + ny * ny)
        if (cornerLength > 0.000001f) {
            nx /= cornerLength
            ny /= cornerLength
        } else if (qx > qy) {
            nx = 1f
            ny = 0f
        } else {
            nx = 0f
            ny = 1f
        }
        if (localX < 0f) nx = -nx
        if (localY < 0f) ny = -ny
        var ovalX = localX
        var ovalY = localY * halfWidth / halfHeight.coerceAtLeast(0.000001f)
        val ovalLength = sqrt(ovalX * ovalX + ovalY * ovalY)
        if (ovalLength > 0.000001f) {
            ovalX /= ovalLength
            ovalY /= ovalLength
        } else {
            ovalX = nx
            ovalY = ny
        }
        if (normalMix == .5f) {
            nx += ovalX
            ny += ovalY
        } else {
            nx += (ovalX - nx) * normalMix
            ny += (ovalY - ny) * normalMix
        }
        val length = sqrt(nx * nx + ny * ny)
        if (length <= 0.000001f) return Offset.Zero
        return Offset(nx / length * inverseAxisX, ny / length * inverseAxisY)
    }

    private companion object {
        const val CornerExpansion = 1.5286649465560913f
        const val CornerAdjustment = 0.5286649465560913f
    }
}

/**
 * 多体 SDF 融球联合（1:1 from NavigationNativeUnion:multipleField + createPath）。
 * 逐对 smin 折叠：`d = mix(b, a, h) − r·h·(1−h)`，`r = smin·(0.5 − 0.5·dot(na,nb))`。
 */
internal class MeloXSdfUnion(
    private val capsules: List<Pair<Rect, Offset>>, // (bounds, radii)
    private val smoothness: Float,
) {
    private val elements = capsules.map { (b, r) -> MeloXSdfElement(b, r) }
    private val bounds = Rect(
        capsules.minOf { it.first.left }, capsules.minOf { it.first.top },
        capsules.maxOf { it.first.right }, capsules.maxOf { it.first.bottom },
    )
    private val centerY = capsules.sumOf { it.first.center.y.toDouble() }.toFloat() / capsules.size
    private val sample = FloatArray(3)

    private fun field(x: Float, y: Float, output: FloatArray = FloatArray(3)): FloatArray {
        var ad = elements[0].distance(x, y)
        var ax = elements[0].gradient(x, y).x
        var ay = elements[0].gradient(x, y).y
        for (i in 1 until elements.size) {
            val bd = elements[i].distance(x, y)
            val bn = elements[i].gradient(x, y)
            val radius = smoothness * (.5f - .5f * (ax * bn.x + ay * bn.y)).coerceIn(0f, 1f)
            val h = if (radius <= .000001f) { if (ad < bd) 1f else 0f }
            else (.5f + .5f * (bd - ad) / radius).coerceIn(0f, 1f)
            ad = bd + (ad - bd) * h - radius * h * (1f - h)
            ax = bn.x + (ax - bn.x) * h
            ay = bn.y + (ay - bn.y) * h
        }
        output[0] = ad; output[1] = ax; output[2] = ay
        return output
    }

    private fun distance(x: Float, y: Float): Float = field(x, y, sample)[0]

    private fun edgeY(x: Float, outer: Float): Float {
        var lo = outer
        var hi = centerY
        repeat(20) {
            val mid = (lo + hi) * .5f
            if (distance(x, mid) > 0f) lo = mid else hi = mid
        }
        return (lo + hi) * .5f
    }

    /**
     * 生成联合轮廓 Path（坐标系 = 传入 capsules 的坐标）。
     * 用官方同款「上下扫描线 + 中点细分」，深度 12 足够（保真 vs 开销平衡）。
     */
    fun createUnionPath(guard: Float = 1f): Path {
        val top = bounds.top - guard
        val bottom = bounds.bottom + guard
        val stopXs = buildList {
            capsules.forEach { (b, _) ->
                add(b.left); add(b.right); add(b.center.x)
                add(b.left + b.width * .125f); add(b.right - b.width * .125f)
            }
        }.filter { it >= bounds.left - guard && it <= bounds.right + guard }.distinct().sorted()
        val path = Path()
        fun append(left: Float, right: Float) {
            val points = ArrayList<Float>(64)
            fun subdivide(x0: Float, y0: Float, x1: Float, y1: Float, outer: Float, depth: Int) {
                val xm = (x0 + x1) * .5f
                val ym = edgeY(xm, outer)
                val refine = abs(x1 - x0) > 8f || abs(ym - (y0 + y1) * .5f) > .125f
                if (depth < 12 && refine) {
                    subdivide(x0, y0, xm, ym, outer, depth + 1)
                    subdivide(xm, ym, x1, y1, outer, depth + 1)
                } else points.add(x1)
            }
            val part = stopXs.filter { it >= left && it <= right }
            val ordered = part
            for (i in 0 until ordered.lastIndex.coerceAtLeast(0)) {
                val x0 = ordered[i]
                val x1 = ordered[i + 1]
                subdivide(x0, edgeY(x0, top), x1, edgeY(x1, top), top, 0)
            }
            if (points.isEmpty()) {
                val y = edgeY((left + right) * .5f, top)
                path.moveTo(left, y)
                path.lineTo(right, y)
            } else {
                path.moveTo(ordered.first(), edgeY(ordered.first(), top))
                points.forEach { path.lineTo(it, edgeY(it, top)) }
            }
        }
        // 简单近似：一个包围矩形 + 上下扫描。三体同排时足够平滑。
        // 若要更精细的「多段轮廓」（分离时各画各的），可参照官方 axisRanges 拆段；
        // 当前用途（收缩态三体紧邻）退化为一段联合即可。
        append(bounds.left - guard, bounds.right + guard)
        // 下边缘同构（对称拓扑：distance 场对 y 对称扫描，直接复用上边缘镜像）。
        // 为保持 winding 正确，这里重新扫下边缘。
        val bottomPoints = ArrayList<Float>(64)
        fun subdivB(x0: Float, x1: Float, depth: Int) {
            val xm = (x0 + x1) * .5f
            val ym = edgeY(xm, bottom)
            val refine = abs(x1 - x0) > 8f || abs(ym - (edgeY(x0, bottom) + edgeY(x1, bottom)) * .5f) > .125f
            if (depth < 12 && refine) {
                subdivB(x0, xm, depth + 1)
                subdivB(xm, x1, depth + 1)
            } else bottomPoints.add(x1)
        }
        val rightEdge = bounds.right + guard
        val leftEdge = bounds.left - guard
        bottomPoints.clear()
        subdivB(leftEdge, rightEdge, 0)
        var lastX = leftEdge
        bottomPoints.forEach { x ->
            path.lineTo(x, edgeY(x, bottom))
            lastX = x
        }
        path.lineTo(rightEdge, edgeY(rightEdge, bottom))
        path.close()
        return path
    }

    companion object {
        fun roundedRectRadii(bounds: Rect, radiusPx: Float): Pair<Rect, Offset> = bounds to Offset(radiusPx, radiusPx)
    }
}