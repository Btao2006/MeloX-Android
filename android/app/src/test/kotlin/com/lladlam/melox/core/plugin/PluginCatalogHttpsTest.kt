package com.lladlam.melox.core.plugin

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PluginCatalogHttpsTest {
    private val scope = CatalogScope("plugin:org.example.fixture", "a".repeat(64), "albums", "albumDetail", "album.info", 1, "anonymous")
    private val query = CatalogShape.Record(mapOf("id" to CatalogShape.Text(30)))
    private val endpoint = "https://api.example.test/catalog"
    @Test fun requestIsPinnedToLiteralEndpointAndReadSchema() {
        val transport = PluginCatalogHttps(scope, endpoint, "GET", query, null)
        val request = transport.plan(JSONObject().put("id","x/y?next=1"), null, null)
        assertEquals("api.example.test",request.url.host); assertEquals("/catalog",request.url.encodedPath)
        assertEquals("x/y?next=1", request.url.queryParameter("id")); assertEquals(setOf("id"),request.url.queryParameterNames)
        assertTrue(runCatching { transport.plan(JSONObject().put("id","1").put("token","private"),null,null) }.isFailure)
        assertTrue(runCatching { transport.plan(JSONObject().put("id","1"),JSONObject(),null) }.isFailure)
        assertTrue(runCatching { transport.read(JSONObject().put("id","1"),null,null) { false } }.isFailure)
    }
    @Test fun unknownIdentityAndNonCanonicalTargetsFailBeforeDispatch() {
        for (url in listOf("http://api.example.test/catalog","https://user@api.example.test/catalog",
            endpoint+"?dynamic=1",endpoint+"#part","https://api.example.test:443/catalog","https://api.example.test/%2e%2e/private")) {
            assertTrue(url, runCatching { PluginCatalogHttps(scope,url,"GET",query,null) }.isFailure)
        }
        val linked = scope.copy(identityPolicy = "linked")
        val transport = PluginCatalogHttps(linked,endpoint,"GET",query,null,credentialHeaders=setOf("Authorization"))
        assertTrue(runCatching { transport.plan(JSONObject().put("id","1"),null,null) }.isFailure)
        val wrong = object: PluginCatalogHttps.Identity {
            override val scope = linked.copy(revision=2)
            override fun current() = true
            override fun headers(): Map<String,String> = error("must not read credentials")
        }
        assertTrue(runCatching { transport.plan(JSONObject().put("id","1"),null,wrong) }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { PluginCatalogHttps(scope,endpoint,"GET",query,null,credentialHeaders=setOf("Authorization")) }.isFailure)
    }
}
