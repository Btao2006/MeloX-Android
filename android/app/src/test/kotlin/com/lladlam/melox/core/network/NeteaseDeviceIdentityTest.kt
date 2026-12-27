package com.lladlam.melox.core.network

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 锁住 2026-11-30「设备档案」的契约：
 * 1. deviceId 是 52 位大写 hex，且同一进程内反复读取不变（修复前是每个实例随机）；
 * 2. NMTID / _ntes_nuid / _ntes_nnid 持久稳定（修复前是每请求随机）；
 * 3. iOS 档案与 UA 同源，weapi 网页档案与桌面 UA 同源（修复前会 iOS 字段配桌面 UA）。
 */
class NeteaseDeviceIdentityTest {
    @Before
    fun resetBefore() = NeteaseDeviceIdentity.reset()

    @After
    fun resetAfter() = NeteaseDeviceIdentity.reset()

    @Test
    fun deviceIdIs52UppercaseHexAndStable() {
        val first = NeteaseDeviceIdentity.deviceId
        assertTrue("deviceId=$first", Regex("^[0-9A-F]{52}$").matches(first))
        assertEquals(first, NeteaseDeviceIdentity.deviceId)
        assertEquals(first, NeteaseDeviceIdentity.peekDeviceId())
    }

    @Test
    fun nmtidIs32HexAndStable() {
        val first = NeteaseDeviceIdentity.nmtid
        assertTrue("nmtid=$first", Regex("^[0-9a-f]{32}$").matches(first))
        assertEquals(first, NeteaseDeviceIdentity.nmtid)
    }

    @Test
    fun ntesNnidEmbedsNuidAndStaysStable() {
        val nuid = NeteaseDeviceIdentity.ntesNuid
        val nnid = NeteaseDeviceIdentity.ntesNnid
        assertTrue("nnid=$nnid nuid=$nuid", nnid.startsWith("$nuid,"))
        assertEquals(nuid, NeteaseDeviceIdentity.ntesNuid)
        assertEquals(nnid, NeteaseDeviceIdentity.ntesNnid)
    }

    @Test
    fun resetRegeneratesIdentity() {
        val before = NeteaseDeviceIdentity.deviceId
        NeteaseDeviceIdentity.reset()
        assertNotEquals(before, NeteaseDeviceIdentity.deviceId)
    }

    @Test
    fun iosProfileMatchesUserAgent() {
        assertTrue(NeteaseDeviceIdentity.USER_AGENT.contains("iPhone"))
        assertTrue(NeteaseDeviceIdentity.USER_AGENT.contains(NeteaseDeviceIdentity.OS_VERSION))
        assertEquals("iPhone OS", NeteaseDeviceIdentity.OS)
        assertEquals("distribution", NeteaseDeviceIdentity.CHANNEL)
    }

    @Test
    fun webProfileMatchesLoginWebViewUserAgent() {
        // 与 ui/account/NeteaseLoginScreen.kt 的 `settings.userAgentString` 逐字一致：
        // weapi 是浏览器通道，身份必须跟登录来源同源，否则就是 UA/header 混搭。
        assertEquals(
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36",
            NeteaseDeviceIdentity.WEB_USER_AGENT,
        )
        assertEquals("pc", NeteaseDeviceIdentity.WEB_OS)
        // 不能带 Edge 尾巴 —— 登录 WebView 是 Chrome。
        assertTrue(!NeteaseDeviceIdentity.WEB_USER_AGENT.contains("Edg/"))
    }
}
