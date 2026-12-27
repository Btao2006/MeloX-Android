package com.lladlam.melox.core.plugin

import com.lladlam.melox.core.provider.netease.LegacyNeteaseMutation
import com.lladlam.melox.core.provider.qishui.LegacyCarAdapter
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OfflineMutationBoundaryTest {
    @Test fun carIntentIsSingleTargetAndCannotEscalate() {
        val payload = """{"media":[{"id":"19","type":"track"}],"scene":"","collect_action":1}"""
        fun plan(body: String) = JSONObject().put("id", "19").put("operation", "collect")
            .put("favorite", true).put("payload", body)
        assertEquals("/media/collect/", LegacyCarAdapter.validate(plan(payload), "19", true).first)
        for (invalid in listOf(payload.replace("19", "18"), payload.replace("track", "video"),
            payload.replace("]", ",{}]"), payload.replace("scene", "url"), payload.replace(":1}", ":true}"))) {
            assertTrue(runCatching { LegacyCarAdapter.validate(plan(invalid), "19", true) }.isFailure)
        }
        assertTrue(runCatching { LegacyCarAdapter.validate(plan(payload), "19", false) }.isFailure)
        assertTrue(runCatching { LegacyCarAdapter.validate(plan(payload), "foreign:19", true) }.isFailure)
    }
    @Test fun numericIdsMustNotRoundAndWorkerCannotSupplyOwner() {
        val id = 9007199254740993L
        val target = JSONObject().put("trackId", id).put("like", true)
        fun checkPlan(body: String, op: String = "songLike") = LegacyNeteaseMutation.validate(
            JSONObject().put("operation", op).put("payload", body), "songLike", target)
        val valid = """{"trackId":"$id","like":true}"""
        assertEquals(id, checkPlan(valid).getLong("trackId"))
        assertTrue(runCatching { checkPlan(valid, "playlistDelete") }.isFailure)
        for (bad in listOf(valid.replace("true", "1"), valid.replace("true", "false"),
            valid.replace("}", ",\"userid\":1}"), valid.replace("$id", "7"), target.toString())) {
            assertTrue(runCatching { checkPlan(bad) }.isFailure)
        }
    }
    @Test fun challengeHostIsExplicitAndDisjointFromTheAccountDomain() {
        val json = """{"id":"org.example.qr","name":"Example","version":"1.0.0","entry":"index.js","apiVersion":1,
          "capabilities":["search","ui","authentication"],"networkDomains":["api.example.org","login.example.org"],
          "authentication":{"type":"apiToken","header":"Cookie","prefix":"sid=","domains":["api.example.org"]},
          "contributions":[{"id":"login","title":"Login","slot":"pluginDetails"}],"loginJarHost":"login.example.org"}"""
        assertEquals("login.example.org", PluginManifestParser.parse(json).loginJarHost)
        for (host in listOf("api.example.org", "unlisted.example.org", "*.example.org")) {
            assertTrue(runCatching { PluginManifestParser.parse(JSONObject(json).put("loginJarHost", host).toString()) }.isFailure)
        }
    }
}
