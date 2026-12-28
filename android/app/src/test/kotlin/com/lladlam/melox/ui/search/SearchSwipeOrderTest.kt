package com.lladlam.melox.ui.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchSwipeOrderTest {
    @Test fun fullSwipeKeepsTheSelectedQueueActionAndDoesNotMutateInputs() {
        val actions = listOf("playNext", "addToQueue", "other")
        assertEquals(listOf("addToQueue", "playNext", "other"), actions.preferredFirst(1))
        assertEquals(listOf("playNext", "addToQueue", "other"), actions)
        assertSame(actions, actions.preferredFirst(0))
    }

    @Test fun unavailableEdgesCancelPressesButNotVerticalScrolling() {
        assertTrue(isUnavailableSwipe(30f, 1f, rtl = false, hasStart = false, hasEnd = true))
        assertFalse(isUnavailableSwipe(-30f, 1f, rtl = false, hasStart = false, hasEnd = true))
        assertTrue(isUnavailableSwipe(-30f, 1f, rtl = true, hasStart = false, hasEnd = true))
        assertFalse(isUnavailableSwipe(30f, 1f, rtl = true, hasStart = false, hasEnd = true))
        assertFalse(isUnavailableSwipe(1f, 20f, rtl = false, hasStart = false, hasEnd = false))
        assertFalse(isUnavailableSwipe(0f, 0f, rtl = false, hasStart = false, hasEnd = false))
    }

    @Test fun disabledOrMissingActionsDoNotBecomeAvailableAfterReordering() {
        assertEquals(emptyList<String>(), emptyList<String>().preferredFirst(1))
        val single = listOf("playNext")
        assertSame(single, single.preferredFirst(1))
        assertSame(single, single.preferredFirst(-1))
    }
}
