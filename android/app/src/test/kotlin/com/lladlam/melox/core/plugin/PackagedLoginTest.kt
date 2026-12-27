package com.lladlam.melox.core.plugin

import java.io.File
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import com.lladlam.melox.core.plugin.PluginNativeSignIn.Mode
import com.lladlam.melox.ui.plugin.linkedLoginTarget

class PackagedLoginTest {
    @Test fun deploymentMatchesLoginContracts() {
        val dir = System.getenv("MELOX_LOGIN_PACKAGES")
        assumeTrue("set MELOX_LOGIN_PACKAGES to the staged bundles", !dir.isNullOrBlank())
        val all = File(requireNotNull(dir)).listFiles()!!.filter { it.extension == "melox-plugin" }
        assertEquals(13, all.size)
        val states = all.map { file ->
            val pkg = PluginArchiveReader.read(file.readBytes())
            assertTrue(file.name, pkg.integrityChecked)
            val m = pkg.manifest
            assertTrue(file.name, m.isMusicSource)
            val state = PluginManager.State(m, PluginManager.Status.Enabled, archiveSha256 = pkg.archiveSha256, integrityChecked = true)
            for (route in m.loginMethods) {
                if (route.startsWith("qr:entry:")) {
                    assertTrue(m.contributions.any { it.id == route.removePrefix("qr:entry:") && it.slot == PluginUiSlot.PluginDetails })
                } else if (route == "web:spotifyWeb") {
                    assertNotNull(linkedLoginTarget(state))
                    assertNull(linkedLoginTarget(state.copy(archiveSha256 = "0".repeat(64))))
                } else {
                    val mode = when (route) {
                        "web:neteaseWeb", "qr:neteaseQr" -> Mode.NeteaseSms
                        else -> Mode.entries.single { it.wire == route.substringAfter(':') }
                    }
                    assertTrue("unreachable: $route", PluginNativeSignIn.allowed(state, mode))
                    assertFalse(PluginNativeSignIn.allowed(state.copy(integrityChecked = false), mode))
                    assertFalse(PluginNativeSignIn.allowed(state.copy(status = PluginManager.Status.Disabled), mode))
                    assertFalse(PluginNativeSignIn.allowed(state.copy(archiveSha256 = "0".repeat(64)), mode))
                }
            }
            m.sourceId.value.substringAfterLast('.') to m.loginMethods
        }.toMap()
        assertEquals(13, states.size)
        assertEquals(listOf("phone:neteaseSms", "web:neteaseWeb", "qr:neteaseQr"), states["netease"])
        assertEquals(listOf("phone:qqSms", "qr:qqQr", "qr:wechatQr"), states["qqmusic"])
        assertEquals(setOf("local", "jellyfin", "feiniu"), states.filterValues { it.isEmpty() }.keys)
    }
}
