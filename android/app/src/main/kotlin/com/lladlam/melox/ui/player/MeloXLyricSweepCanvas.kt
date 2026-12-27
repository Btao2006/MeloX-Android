package com.lladlam.melox.ui.player

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import kotlin.math.roundToInt

/** Restore straight onto the already painted backdrop, OUTSIDE reveal and edge fade.
 * ADD is the pre-29 spelling of Plus. Never apply this to the plugin/menu siblings. */
internal fun Modifier.lyricLight(enabled: Boolean): Modifier = if (!enabled) this else drawWithCache {
    val add = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }
    onDrawWithContent {
        val canvas = drawContext.canvas.nativeCanvas
        val checkpoint = canvas.saveLayer(0f, 0f, size.width, size.height, add)
        try {
            drawContent()
        } finally {
            canvas.restoreToCount(checkpoint)
        }
    }
}

internal class SweepMask(
    val sweep: LyricSweep,
    val left: Float,
    val right: Float,
    reduction: Float,
) {
    private val matrix = Matrix()
    private val gradient = LinearGradient(
        -sweep.width / 2, 0f, sweep.width / 2, 0f,
        IntArray(17) { i ->
            val p = (if (sweep.direction > 0) 16 - i else i) / 16f
            (sweepAlpha(p, reduction) * 255).roundToInt() shl 24
        },
        null, Shader.TileMode.CLAMP,
    )
    private val paint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }

    fun apply(canvas: Canvas, time: Long, top: Float, bottom: Float) {
        val center = sweep.center(time)
        if (center.isFinite()) {
            matrix.setTranslate(center, 0f)
            gradient.setLocalMatrix(matrix)
            paint.shader = gradient
            paint.alpha = 255
        } else {
            if (center * sweep.direction > 0) return
            paint.shader = null
            paint.alpha = 51
        }
        canvas.drawRect(left, top, right, bottom, paint)
    }
}

internal data class SweepRow(
    val top: Float,
    val bottom: Float,
    val start: Int,
    val end: Int,
    val masks: List<SweepMask>,
) {
    val startTime = masks.minOfOrNull { it.sweep.startTime } ?: Long.MIN_VALUE
    val endTime = masks.maxOfOrNull { it.sweep.endTime } ?: Long.MIN_VALUE
}

private class DirectionRun(val direction: Int, val spans: MutableList<SweepSpan> = mutableListOf()) {
    val left get() = spans.minOf { minOf(it.from, it.to) }
    val right get() = spans.maxOf { maxOf(it.from, it.to) }
}

internal fun TextLayoutResult.sweepRows(
    clusters: List<SweepCluster>, width: Float, reduction: Float, padding: Float,
): List<SweepRow> {
    val lines = clusters.groupBy { getLineForOffset(it.offset) }
    return List(lineCount) { index ->
        val runs = mutableListOf<DirectionRun>()
        for (cluster in lines[index].orEmpty()) {
            var box = getBoundingBox(cluster.offset)
            for (i in cluster.offset + 1 until cluster.limit) {
                val next = getBoundingBox(i)
                if (next.width > 0) box = box.copy(left = minOf(box.left, next.left), right = maxOf(box.right, next.right))
            }
            val d = if (getBidiRunDirection(cluster.offset) == ResolvedTextDirection.Rtl) -1 else 1
            val s = cluster.syllable
            if (box.width <= 0f || !box.width.isFinite()) {
                // Some shapers assign all advance to the first code point of a ligature.
                val spans = runs.lastOrNull()?.spans ?: continue
                spans[spans.lastIndex] = spans.last().copy(end = maxOf(spans.last().end, s.endTimeMs))
                continue
            }
            if (runs.lastOrNull()?.direction != d) runs += DirectionRun(d)
            runs.last().spans += SweepSpan(s.startTimeMs, s.endTimeMs,
                if (d > 0) box.left else box.right, if (d > 0) box.right else box.left)
        }
        // Logical order drives timing; visual order partitions the single shaped row mask.
        runs.sortBy { it.left }
        val masks = runs.mapIndexed { i, run ->
            val left = if (i == 0) -padding else (runs[i - 1].right + run.left) / 2
            val right = if (i == runs.lastIndex) size.width + padding else (run.right + runs[i + 1].left) / 2
            SweepMask(LyricSweep(run.spans, run.direction, width), left, right, reduction)
        }
        SweepRow(getLineTop(index), getLineBottom(index), getLineStart(index), getLineEnd(index), masks)
    }
}
