package com.lladlam.melox.core.music.provider

import org.junit.Assert.*
import org.junit.Test

class LanMediaReadGuardTest {
    @Test fun identicalLabelsDoNotTransferGrantAcrossInstancesOrGeneration() {
        data class Provider(val name: String)
        val initial = Provider("box"); var selected: Provider? = initial; var generation = 8L
        var sameServer = true; var checks = 0
        val current = lanMediaReadGuard(initial,8,{ generation },{ selected }) { checks++; sameServer }
        assertTrue(current()); selected=Provider("box"); assertFalse(current()); selected=null; assertFalse(current())
        selected=initial; generation++; assertFalse(current()); assertEquals(1,checks)
        generation=8; sameServer=false; assertFalse(current()); assertEquals(2,checks)
    }
}
