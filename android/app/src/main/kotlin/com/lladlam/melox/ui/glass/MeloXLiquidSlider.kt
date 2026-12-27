package com.lladlam.melox.ui.glass

/*
 * Thin MeloX wrapper around the directly ported AndroidLiquidGlass Catalog demo.
 * Upstream is licensed under Apache-2.0:
 * https://github.com/Kyant0/AndroidLiquidGlass/blob/main/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/components/LiquidSlider.kt
 */

import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import com.lladlam.melox.ui.glass.liquidsliderdemo.MeloXDemoLiquidSlider
import com.lladlam.melox.ui.settings.MeloXSettingsRuntime
import kotlin.math.roundToInt

@Composable
fun MeloXLiquidSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onTransientValueChange: (Float) -> Unit = {},
    onValueChangeFinished: () -> Unit = {},
    valueRange: ClosedFloatingPointRange<Float>,
    stepSize: Float = 0f,
    visibilityThreshold: Float = 0.01f,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    require(valueRange.endInclusive > valueRange.start) { "valueRange must not be empty" }
    require(stepSize >= 0f) { "stepSize must be non-negative" }
    val externalValue = quantizeMeloXSliderValue(value, valueRange, stepSize)
    var transientValue by remember { mutableFloatStateOf(externalValue) }
    var interacting by remember { mutableStateOf(false) }
    // Mirror of the last externalValue this effect has seen. `externalValue` lags a
    // committed drag by one recomposition, so when `interacting` flips false the
    // effect re-runs while `externalValue` still holds the STALE pre-drag value —
    // blindly copying it snapped the thumb back to the old value (the "release
    // rewinds" bug). Only a genuine CHANGE in externalValue (real outside edit,
    // e.g. reset, or the post-drag recomposition echoing our own commit) may
    // overwrite transientValue; an unchanged echo is ignored.
    var lastSeenExternal by remember { mutableFloatStateOf(externalValue) }
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestOnTransientValueChange by rememberUpdatedState(onTransientValueChange)
    val latestOnValueChangeFinished by rememberUpdatedState(onValueChangeFinished)
    val steps = if (stepSize > 0f) {
        (((valueRange.endInclusive - valueRange.start) / stepSize).roundToInt() - 1).coerceAtLeast(0)
    } else 0

    LaunchedEffect(externalValue, interacting) {
        if (!interacting && externalValue != lastSeenExternal) {
            transientValue = externalValue
        }
        lastSeenExternal = externalValue
    }

    fun finish() {
        val settled = quantizeMeloXSliderValue(transientValue, valueRange, stepSize)
        transientValue = settled
        // 无条件提交 settled：live 滑块拖动中已把 raw 值写进 prefs，若这里
        // 条件跳过（settled == externalValue），value state 不会更新而 prefs
        // 残留 raw 值，导致「无法锁定自动/松手跳回」。总是提交才能覆盖残留。
        latestOnValueChange(settled)
        interacting = false
        latestOnValueChangeFinished()
    }

    val semantics = Modifier.semantics(mergeDescendants = true) {
        if (contentDescription != null) this.contentDescription = contentDescription
        progressBarRangeInfo = ProgressBarRangeInfo(transientValue, valueRange, steps)
        if (enabled) {
            setProgress { requested ->
                transientValue = quantizeMeloXSliderValue(requested, valueRange, stepSize)
                finish()
                true
            }
        }
    }
    // ⚠ 走门控入口，不要直接读 `LocalMeloXBackdrop.current`（见 `MeloXGlassSafety.kt` 说明）。
    val backdrop = meloXGlassBackdrop()
    if (backdrop == null || meloXChromeFrosted()) {
        Slider(
            value = transientValue,
            onValueChange = {
                interacting = true
                transientValue = it.coerceIn(valueRange)
                latestOnTransientValueChange(transientValue)
            },
            onValueChangeFinished = ::finish,
            valueRange = valueRange,
            steps = steps,
            enabled = enabled,
            modifier = modifier.then(semantics),
        )
        return
    }

    MeloXDemoLiquidSlider(
        value = { transientValue },
        onValueChange = {
            interacting = true
            transientValue = it.coerceIn(valueRange)
            latestOnTransientValueChange(transientValue)
        },
        onValueChangeFinished = ::finish,
        valueRange = valueRange,
        visibilityThreshold = visibilityThreshold,
        backdrop = backdrop,
        enabled = enabled,
        modifier = modifier.then(semantics),
    )
}

internal fun quantizeMeloXSliderValue(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    stepSize: Float,
): Float {
    val clamped = value.coerceIn(range.start, range.endInclusive)
    if (stepSize <= 0f) return clamped
    val steps = ((clamped - range.start) / stepSize).roundToInt()
    return (range.start + steps * stepSize).coerceIn(range.start, range.endInclusive)
}
