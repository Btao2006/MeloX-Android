package com.lladlam.melox.ui.search

import com.lladlam.melox.ui.AppTab
import com.lladlam.melox.ui.rootBackTab
import org.junit.Assert.assertEquals
import org.junit.Test

/** Back navigation must reach a visible root even when Home is hidden (upstream 18fa0d04). */
class SearchQueryTest {
    @Test fun backCanReachRootWhenHomeIsHidden() {
        assertEquals(AppTab.Library, rootBackTab(listOf(AppTab.Library, AppTab.Settings)))
        assertEquals(AppTab.Home, rootBackTab(listOf(AppTab.Library, AppTab.Home)))
        assertEquals(AppTab.Settings, rootBackTab(listOf(AppTab.Settings)))
    }
}
