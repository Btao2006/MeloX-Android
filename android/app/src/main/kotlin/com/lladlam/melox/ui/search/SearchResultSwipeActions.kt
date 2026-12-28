package com.lladlam.melox.ui.search

import android.os.Build
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.lladlam.melox.ui.glass.MeloSfTypefaceCache
import com.lladlam.melox.ui.glass.MeloXSwipeAction
import com.lladlam.melox.ui.glass.MeloXSwipeActionRow
import io.github.neoruaa.glasmio.icons.GlasmioIconProvider
import io.github.neoruaa.glasmio.ui.GlasmioContextualAction
import io.github.neoruaa.glasmio.ui.GlasmioListSwipeActions
import io.github.neoruaa.glasmio.ui.GlasmioSwipeActionStyle
import io.github.neoruaa.glasmio.ui.GlasmioSwipeActionsConfiguration
import io.github.neoruaa.glasmio.ui.GlasmioSwipeActionsState
import io.github.neoruaa.glasmio.ui.rememberGlasmioSwipeActionsState
import kotlin.math.abs

// Glasmio always commits the outermost action. Keep the user's queue preference, not just the label.
internal fun <T> List<T>.preferredFirst(index: Int): List<T> =
    if (index !in indices || index == 0) this else listOf(this[index]) + take(index) + drop(index + 1)

private fun List<MeloXSwipeAction>.asSwipeEdge(fullSwipe: Boolean): GlasmioSwipeActionsConfiguration? {
    if (isEmpty()) return null
    return GlasmioSwipeActionsConfiguration(
        actions = map { action ->
            GlasmioContextualAction(
                title = action.label,
                systemName = action.symbol.sfSymbolName,
                backgroundColor = action.color,
                presentation = GlasmioSwipeActionStyle.SymbolAndLabelTall,
                handler = action.onInvoke,
            )
        },
        performsFirstActionWithFullSwipe = fullSwipe,
    )
}

// LazyColumn does not supply GlasmioGroupedList's shared state. Own it per result list,
// not per item, so opening another row or scrolling dismisses the previous actions.
@Composable
internal fun rememberSearchSwipeState(list: LazyListState): GlasmioSwipeActionsState? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val state = rememberGlasmioSwipeActionsState()
    LaunchedEffect(list, state) {
        snapshotFlow { list.isScrollInProgress }.collect { if (it) state.close() }
    }
    return state
}

// On an unavailable edge Glasmio leaves the drag unconsumed. Without a slop guard,
// combinedClickable can turn a horizontal drag into a click or a long press.
internal fun isUnavailableSwipe(dx: Float, dy: Float, rtl: Boolean, hasStart: Boolean, hasEnd: Boolean): Boolean =
    abs(dx) > abs(dy) && if ((dx > 0f) != rtl) !hasStart else !hasEnd

@Composable
internal fun SearchResultSwipeActions(
    state: GlasmioSwipeActionsState?,
    startActions: List<MeloXSwipeAction>,
    endActions: List<MeloXSwipeAction>,
    startFullSwipeActionIndex: Int,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    content: @Composable () -> Unit,
) {
    if (state == null) {
        MeloXSwipeActionRow(startActions, endActions, startFullSwipeActionIndex, onClick, onLongClick,
            content = content)
        return
    }
    val context = LocalContext.current
    val font = remember(context) { MeloSfTypefaceCache.obtainBrandMerged(context) }
    val hasStart = startActions.isNotEmpty()
    val hasEnd = endActions.isNotEmpty()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val guard = if (hasStart && hasEnd) Modifier else Modifier.pointerInput(state, hasStart, hasEnd, rtl) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!hasStart && !hasEnd) state.close()
            awaitTouchSlopOrCancellation(down.id) { change, delta ->
                if (isUnavailableSwipe(delta.x, delta.y, rtl, hasStart, hasEnd)) change.consume()
            }
        }
    }
    GlasmioIconProvider(symbolTypeface = font) {
        GlasmioListSwipeActions(
            modifier = guard,
            state = state,
            leadingSwipeActions = startActions.preferredFirst(startFullSwipeActionIndex).asSwipeEdge(true),
            trailingSwipeActions = endActions.asSwipeEdge(true),
        ) {
            Box(Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
                content()
            }
        }
    }
}
