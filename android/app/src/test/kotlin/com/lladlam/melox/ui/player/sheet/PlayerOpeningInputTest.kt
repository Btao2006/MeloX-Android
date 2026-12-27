package com.lladlam.melox.ui.player.sheet

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class PlayerOpeningInputTest {
    private val host = Rect(0f, 0f, 400f, 800f)

    @Test fun controlsDoNotWaitForTheEndOfTheSpring() = runBlocking {
        val clock = BroadcastFrameClock()
        val state = GlasmioBottomSheetState(CoroutineScope(coroutineContext + clock), 1f, {},
            0.dp, 100.dp, 800.dp, 100.dp, collapsedAnchor)
        var time = 0L
        suspend fun frames(count: Int) {
            repeat(count) { yield(); time += 16_666_667L; clock.sendFrame(time); yield() }
        }
        try {
            assertFalse(state.acceptsPlayerInput)
            state.expand(playerSheetSpring())
            frames(10)
            assertTrue(state.isTransitioning)
            assertTrue(playerContentAlpha(state.progress) > 0f)
            assertTrue(state.acceptsPlayerInput)
            state.beginDrag()
            assertFalse(state.acceptsPlayerInput)
            state.cancelDrag()
            assertTrue(state.acceptsPlayerInput)
            frames(75)
            assertTrue(state.isExpanded && state.acceptsPlayerInput)
            state.collapse(playerSheetSpring())
            assertFalse(state.acceptsPlayerInput)
        } finally { state.dispose() }
    }

    @Test fun onlyAReleasedClosingSpringGivesThePageNewDowns() = runBlocking {
        val clock = BroadcastFrameClock()
        val state = GlasmioBottomSheetState(CoroutineScope(coroutineContext + clock), 1f, {},
            0.dp, 100.dp, 800.dp, 800.dp, expandedAnchor)
        var time = 0L
        suspend fun frames(count: Int) {
            repeat(count) { yield(); time += 16_666_667L; clock.sendFrame(time); yield() }
        }
        try {
            assertFalse(state.passesClosingInput(state.isTransitioning))
            state.beginDrag()
            state.dispatchRawDelta(240f)
            assertFalse(state.passesClosingInput(true))
            state.collapse(playerSheetSpring())
            assertTrue(state.passesClosingInput(state.isTransitioning))
            frames(5)
            assertTrue(state.passesClosingInput(state.isTransitioning))
            state.beginDrag()
            assertFalse(state.passesClosingInput(true))
            state.expand(playerSheetSpring())
            assertTrue(state.acceptsPlayerInput)
            assertFalse(state.passesClosingInput(true))
            frames(75)
            state.collapse(playerSheetSpring())
            frames(75)
            assertTrue(state.isCollapsed)
            assertTrue(state.passesClosingInput(true)) // independent release tail
            assertFalse(state.passesClosingInput(false)) // mini is interactive again
        } finally { state.dispose() }
    }

    @Test fun siblingHitIsSharedButPlayerChildrenAreExcludedUntilUpOrCancel() {
        val gate = PlayerClosingInput()
        val outer = (gate.outer as ModifierNodeElement<*>).create() as PointerInputModifierNode
        val shield = (gate.shield as ModifierNodeElement<*>).create() as PointerInputModifierNode
        assertTrue(outer.sharePointerInputWithSiblings())
        assertFalse(shield.sharePointerInputWithSiblings())
        fun deliver(pressed: Boolean) {
            val change = PointerInputChange(PointerId(1L), 42L, host.center, pressed,
                35L, host.center, !pressed, false)
            val event = PointerEvent(listOf(change))
            for (pass in PointerEventPass.values()) {
                outer.onPointerEvent(event, pass, IntSize(400, 800))
                shield.onPointerEvent(event, pass, IntSize(400, 800))
            }
            assertFalse(change.isConsumed)
        }
        assertTrue(gate.active(true))
        deliver(true)
        assertTrue(gate.active(false))
        deliver(false)
        assertFalse(gate.active(false))
        deliver(true)
        outer.onCancelPointerInput()
        assertFalse(gate.active(false))
    }

    @Test fun drawnControlsMapToLogicalCoordinatesBeforeLanding() {
        val button = Offset(200f, 570f)
        for (step in 31..100) {
            val shell = playerContainerRect(Rect(12f, 700f, 388f, 748f), host, step / 100f)
            val content = playerFullContentRect(shell, host)
            val down = content.topLeft + button * (content.width / host.width)
            val frame = PlayerInputFrame(host, shell, content)
            if (!shell.contains(down) || !host.contains(down)) {
                assertNull(frame.pressOffset(down)) // invisible, never activate it
                continue
            }
            val mapped = down + requireNotNull(frame.pressOffset(down))
            assertEquals(button.x, mapped.x, .001f)
            assertEquals(button.y, mapped.y, .001f)
        }
    }

    @Test fun coverUsesItsOwnFlightAndLandscapeKeepsOneToOneScale() {
        val shell = Rect(20f, 140f, 380f, 780f)
        val moving = Rect(80f, 190f, 320f, 430f)
        val target = Rect(0f, 28f, 400f, 428f)
        val frame = PlayerInputFrame(host, shell, playerFullContentRect(shell, host), moving, target)
        assertEquals(target.center, moving.center + requireNotNull(frame.pressOffset(moving.center)))
        assertNull(frame.pressOffset(Offset(200f, 100f)))
        assertNull(frame.pressOffset(Offset(10f, 260f)))
        val landscape = Rect(10f, 20f, 810f, 420f)
        val revealed = Rect(50f, 90f, 775f, 410f)
        val wide = PlayerInputFrame(landscape, revealed, playerFullContentRect(revealed, landscape))
        assertEquals(Offset(-40f, -70f), wide.pressOffset(Offset(600f, 330f)))
        assertNull(wide.pressOffset(Offset(800f, 330f)))
    }
}
