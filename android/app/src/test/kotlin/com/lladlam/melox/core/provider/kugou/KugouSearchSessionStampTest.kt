package com.lladlam.melox.core.provider.kugou

import org.junit.Assert.*
import org.junit.Test

class KugouSearchSessionStampTest {
    private val fixture = KugouSession(token = "fixture-account-token", userId = 51, vipToken = "",
        vipType = 0, dfid = "fixture-device", mid = "mid", guid = "", dev = "", mac = "", webGl = "")

    @Test fun scopeFollowsSameAccountRefreshAndEditionWithoutKeepingRawIdentity() {
        val stamp = KugouSearchSessionStamp()
        val baseline = stamp.of(fixture)
        assertEquals(baseline, stamp.of(fixture.copy()))
        assertTrue(baseline.matches(Regex("[0-9a-f]{64}")))
        assertFalse(baseline.contains(fixture.token))
        assertNotEquals(baseline, stamp.of(fixture.copy(token = "refreshed")))
        assertNotEquals(baseline, stamp.of(fixture.copy(userId = 99)))
        assertNotEquals(baseline, stamp.of(fixture.copy(dfid = "another-device")))
        assertNotEquals(baseline, stamp.of(fixture.copy(platform = KugouPlatform.Lite)))
        assertNotEquals(baseline, KugouSearchSessionStamp().of(fixture))
    }
}
