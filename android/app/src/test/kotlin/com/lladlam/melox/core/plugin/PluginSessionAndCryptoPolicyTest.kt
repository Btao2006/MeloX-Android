package com.lladlam.melox.core.plugin

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PluginSessionAndCryptoPolicyTest {
    private val sessionManifestJson = """{
        "id":"org.example.session",
        "name":"Session",
        "version":"1.0.0",
        "apiVersion":1,
        "entry":"index.js",
        "capabilities":["authentication","ui"],
        "contributions":[{"id":"login","title":"Login","slot":"pluginDetails"}],
        "networkDomains":["api.example.com","auth.example.com","public.example.com"],
        "authentication":{
            "type":"session",
            "domains":["api.example.com"],
            "loginDomains":["auth.example.com"],
            "fields":["token","uid"],
            "cookieHeader":"token={{token}}; uid={{uid}}",
            "cookieImport":true
        }
    }"""

    @Test
    fun sessionManifestValidatesDomainsFieldsAndPermissions() {
        val manifest = PluginManifestParser.parse(sessionManifestJson)
        assertEquals("session", manifest.authentication?.type)
        assertEquals(setOf("api.example.com"), manifest.authentication?.domains)
        assertEquals(setOf("auth.example.com"), manifest.authentication?.loginDomains)
        assertEquals(listOf("token", "uid"), manifest.authentication?.fields)
        assertTrue(manifest.authentication?.cookieImport == true)
        assertTrue(PluginPermissions.describe(manifest).contains("会话字段：token, uid"))
        assertTrue(PluginPermissions.expands(
            manifest.copy(authentication = manifest.authentication!!.copy(domains = setOf("api.example.com"))),
            manifest.copy(authentication = manifest.authentication.copy(domains = setOf("api.example.com", "public.example.com"))),
        ))
        val withSuffix = PluginManifestParser.parse("""{"id":"org.example.media","name":"M","version":"1.0.0","apiVersion":1,"entry":"index.js","capabilities":["playback"],"networkDomains":["api.example.com"],"mediaDomainSuffixes":["cdn.example.com"]}""")
        assertEquals(setOf("cdn.example.com"), withSuffix.mediaDomainSuffixes)
        PluginHttpBroker(withSuffix, use = PluginBrokerUse.ResolvingHttp).use { broker ->
            broker.authorizeMediaUrl("https://edge1.cdn.example.com/song.m4a")
            assertThrows(IllegalArgumentException::class.java) {
                broker.request("""{"url":"https://edge1.cdn.example.com/api"}""")
            }
        }
    }

    @Test
    fun brokerCryptoComputesHashesDjb2AndAesWithoutLeakingOutsideAuthScope() {
        val ctx = PluginBrokerCrypto.Context(
            nowMillis = 1_700_000_000_000L,
            authFields = mapOf("secret" to "hello"),
            jarCookies = mapOf("qrsig" to "xyz"),
            authAllowed = true,
            jarAllowed = true,
        )
        val bindings = JSONArray()
            .put(JSONObject().put("name", "ts").put("op", "concat").put("parts", JSONArray().put("{{now.epochSeconds}}")))
            .put(JSONObject().put("name", "md5").put("op", "md5_hex").put("input", "{{auth.secret}}"))
            .put(JSONObject().put("name", "sha1").put("op", "sha1_hex").put("input", "{{var.ts}} {{auth.secret}}"))
            .put(JSONObject().put("name", "gtk").put("op", "djb2_hash33").put("input", "abc"))
            .put(JSONObject().put("name", "aes").put("op", "aes_128_ecb_hex_upper").put("key", "e82ckenh8dichen8").put("input", "{{auth.secret}}"))
        val vars = PluginBrokerCrypto.evaluateBindings(bindings, ctx)
        assertEquals("1700000000", vars["ts"])
        assertEquals("5d41402abc4b2a76b9719d911017c592", vars["md5"])
        assertEquals(40, vars["sha1"]?.length)
        assertEquals("193485963", vars["gtk"])
        assertTrue((vars["aes"]?.length ?: 0) == 32)

        val deniedCtx = ctx.copy(authAllowed = false)
        assertThrows(IllegalArgumentException::class.java) {
            PluginBrokerCrypto.resolve("{{auth.secret}}", deniedCtx, emptyMap())
        }
    }

    @Test
    fun httpBrokerRejectsUnsupportedContentTypesAndMixOfJarAndCredential() {
        val manifest = PluginManifestParser.parse(sessionManifestJson)
        val lease = PluginAccountVault.Lease(
            manifest.sourceId,
            PluginAccountVault.Account("id-1", "User"),
            "session",
            manifest.authentication,
            fields = mapOf("token" to "tok", "uid" to "42"),
        )
        val jar = linkedMapOf("qrsig" to "123")
        PluginHttpBroker(manifest, lease, loginJar = jar).use { broker ->
            assertThrows(IllegalArgumentException::class.java) {
                broker.request("""{"url":"https://api.example.com/","method":"POST","headers":{"Content-Type":"multipart/form-data"},"body":"x"}""")
            }
            assertThrows(IllegalArgumentException::class.java) {
                broker.request("""{"url":"https://api.example.com/","responseEncoding":"hex"}""")
            }
            assertThrows(IllegalArgumentException::class.java) {
                broker.request("""{"url":"https://api.example.com/","credential":"active","jar":"login"}""")
            }
            assertThrows(IllegalArgumentException::class.java) {
                broker.request("""{"url":"https://public.example.com/","jar":"login"}""")
            }
            assertThrows(IllegalArgumentException::class.java) {
                broker.request("""{"url":"https://api.example.com/?t={{auth.token}}"}""")
            }
            assertThrows(IllegalArgumentException::class.java) {
                broker.request("""{"url":"https://{{auth.token}}.api.example.com/","credential":"active"}""")
            }
        }
    }

    @Test
    fun cookieImportExtractsOnlyDeclaredFieldsAndRejectsInjection() {
        val extracted = PluginAccountVault.parseCookieImport(
            "foo=bar; MUSIC_U=abc123; __csrf=xyz; evil=1\r\n2",
            setOf("MUSIC_U", "__csrf"),
        )
        assertEquals(mapOf("MUSIC_U" to "abc123", "__csrf" to "xyz"), extracted)
        assertFalse("foo" in extracted)
    }

    @Test
    fun uiContractValidatesPollIntervalAndWireContractValidatesSyllables() {
        PluginUiContract.page(JSONObject("""{"title":"QR","template":"connection","controls":[],"pollIntervalMs":2500,"pollControl":"poll"}"""))
        assertThrows(IllegalArgumentException::class.java) {
            PluginUiContract.page(JSONObject("""{"title":"QR","template":"connection","controls":[],"pollIntervalMs":200}"""))
        }
        PluginWireContract.check("lyrics", """{"lines":[{"timeMs":100,"text":"hi","syllables":[{"text":"hi","startTimeMs":100,"endTimeMs":200}]}]}""")
        assertThrows(IllegalArgumentException::class.java) {
            PluginWireContract.check("lyrics", """{"lines":[{"timeMs":100,"text":"hi","syllables":[{"text":"hi","startTimeMs":"bad","endTimeMs":200}]}]}""")
        }
    }
}
