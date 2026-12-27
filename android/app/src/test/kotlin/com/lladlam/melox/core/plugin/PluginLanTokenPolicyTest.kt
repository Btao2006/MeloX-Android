package com.lladlam.melox.core.plugin

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PluginLanTokenPolicyTest {
    private fun manifest() = JSONObject("""{
        "id":"org.example.nas","name":"NAS","version":"1.0.0","apiVersion":1,
        "entry":"index.js","capabilities":["ui"],"lanTokenHeader":"X-Emby-Token",
        "contributions":[{"id":"login","title":"Login","slot":"pluginDetails"}]
    }""")

    @Test fun credentialModesAreExclusiveAndRequireUpgradeApproval() {
        val parsed = PluginManifestParser.parse(manifest().toString())
        assertTrue(parsed.usesLan)
        assertTrue(PluginPermissions.expands(parsed.copy(lanTokenHeader = null), parsed))
        assertThrows(IllegalArgumentException::class.java) {
            PluginManifestParser.parse(manifest().put("lanCookie", "music-token").toString())
        }
        assertThrows(IllegalArgumentException::class.java) {
            PluginManifestParser.parse(manifest().put("lanTokenHeader", "Host").toString())
        }
    }

    @Test fun lanTokenCannotReachAnUnapprovedOrigin() {
        val parsed = PluginManifestParser.parse(manifest().toString())
        val approved = PluginLan.parse("http://192.168.1.42:8096")
        PluginHttpBroker(parsed, lanOrigin = approved, use = PluginBrokerUse.ResolvingHttp).use { broker ->
            broker.authorizeMediaUrl("http://192.168.1.42:8096/Audio/demo/universal")
            assertThrows(IllegalArgumentException::class.java) {
                broker.authorizeMediaUrl("http://192.168.1.42:8097/Audio/demo/universal")
            }
            assertThrows(IllegalArgumentException::class.java) {
                broker.request("""{"url":"http://192.168.1.42:8096/test","method":"DELETE"}""")
            }
            assertThrows(IllegalStateException::class.java) {
                broker.request("""{"url":"http://192.168.1.42:8096/test","method":"DELETE","credential":"active"}""")
            }
        }
    }
}
