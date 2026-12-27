package com.lladlam.melox.ui.player.sheet

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.unit.IntSize

// Strict motion includes the release spring but not the idle mini bar's press effect.
internal fun GlasmioBottomSheetState.passesClosingInput(moving: Boolean): Boolean =
    moving && !isDragging && targetAnchor != expandedAnchor

/**
 * The outer node shares the hit with the page/chrome underneath. The innermost
 * hit is exclusive only among the player's children, so neither the flying sheet
 * nor the warming mini can take the DOWN. Neither node consumes or replays it.
 * Keep both attached through UP: detaching a node in Compose's hit path would
 * cancel a list drag or a button press that outlasted the closing spring.
 */
internal class PlayerClosingInput {
    private var pressed by mutableStateOf(false)
    fun active(closing: Boolean) = closing || pressed
    val outer: Modifier = Hit(this)
    val shield: Modifier = Hit(null)

    private data class Hit(val owner: PlayerClosingInput?) : ModifierNodeElement<HitNode>() {
        override fun create() = HitNode(owner)
        override fun update(node: HitNode) { node.owner = owner }
    }

    private class HitNode(var owner: PlayerClosingInput?) : Modifier.Node(), PointerInputModifierNode {
        override fun sharePointerInputWithSiblings() = owner != null
        override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
            if (pass == PointerEventPass.Initial) owner?.pressed = pointerEvent.changes.any { it.pressed }
        }
        override fun onCancelPointerInput() { owner?.pressed = false }
    }
}
