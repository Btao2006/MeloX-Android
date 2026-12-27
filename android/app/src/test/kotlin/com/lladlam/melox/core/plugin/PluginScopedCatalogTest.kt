package com.lladlam.melox.core.plugin

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PluginScopedCatalogTest {
    private val rule = CatalogScope("plugin:org.example.fixture", "a".repeat(64), "albums", "albumDetail", "album.info", 1, "anonymous")
    private val args = JSONArray().put("17").put(1).put(20)
    private var calls = 0
    private var published = true
    private var linked = true
    private var beforeReturn = {}
    private val adapter = object : CatalogReadAdapter {
        override val scope = rule
        override val output = CatalogShape.Record(mapOf("title" to CatalogShape.Text(20)))
        override val maxCalls = 1
        override fun bind(entryArguments: JSONArray) = object : CatalogBoundRead {
            override val expectedArguments = mapOf("id" to entryArguments.getString(0))
            override fun isCurrent() = linked
            override fun read(current: () -> Boolean): JSONObject {
                check(current()); calls++; beforeReturn()
                return JSONObject().put("title", "fixture").put("internalOnly", "not projected")
            }
        }
    }
    private fun open(version: Int = 2, digest: String = rule.digest, entry: String = rule.entry,
        capability: String = rule.capability, grants: List<CatalogScope> = listOf(rule), requested: List<CatalogScope> = listOf(rule)) =
        PluginScopedCatalog.open(version, rule.source, digest, capability, entry, args, { published },
            CatalogApproval(grants), CatalogApproval(requested), listOf(adapter))
    private fun message(id: String = "17") = JSONObject().put("operation", "catalogRead").put("id", rule.operation)
        .put("args", JSONObject().put("id", id))

    @Test fun hostBindsOriginalInputsAndProjectsOnlyReviewedFields() {
        val session = open()
        args.put(0, "18")
        assertTrue(runCatching { session.read(message("18")) }.isFailure)
        val wrong = message().also { it.getJSONObject("args").put("url", "ignored") }
        assertTrue(runCatching { session.read(wrong) }.isFailure)
        assertEquals(0, calls)
        val result = session.read(message())
        assertEquals(200, result.getInt("status"))
        assertEquals(setOf("title"), result.getJSONObject("data").keys().asSequence().toSet())
        assertTrue(runCatching { session.read(message()) }.isFailure)
        assertEquals(1, calls)
    }
    @Test fun legacyMediaArtAuthAndUnreviewedInstallationsCannotConsumeScope() {
        for (v in listOf(1,3)) assertTrue(runCatching { open(version = v) }.isFailure)
        assertTrue(runCatching { open(digest = "b".repeat(64)) }.isFailure)
        assertTrue(runCatching { open(grants = emptyList()) }.isFailure)
        assertTrue(runCatching { open(requested = listOf(rule.copy(revision = 2))) }.isFailure)
        for (entry in listOf("resolvePlayback", "resolveDownload", "artwork", "authenticationStatus", "oauth")) {
            val session = open(entry = entry)
            assertFalse(session.available); assertTrue(runCatching { session.read(message()) }.isFailure)
        }
        assertTrue(runCatching { open(capability = "search").read(message()) }.isFailure)
        assertFalse(open(grants = emptyList(), requested = emptyList()).available)
        assertEquals(0, calls)
    }
    @Test fun changedAccountOrInstallationStopsDispatchOrOutput() {
        val session = open()
        linked = false
        assertTrue(runCatching { session.read(message()) }.isFailure)
        assertEquals(0, calls)
        linked = true
        assertTrue(runCatching { session.read(message()) }.isFailure)
        val next = open()
        beforeReturn = { published = false }
        assertTrue(runCatching { next.read(message()) }.isFailure)
        assertEquals(1, calls)
    }
    @Test fun immutableFiniteApprovalRequiresEveryTupleAndRejectsAmbiguity() {
        val source = mutableListOf(rule)
        val approval = CatalogApproval(source)
        source.clear()
        assertTrue(approval.covers(CatalogApproval(emptyList())))
        assertTrue(approval.covers(CatalogApproval(listOf(rule))))
        for (extra in listOf(rule.copy(digest = "b".repeat(64)), rule.copy(entry = "other"),
            rule.copy(identityPolicy = "linked"), rule.copy(revision = 2))) {
            assertFalse(approval.covers(CatalogApproval(listOf(extra))))
        }
        assertTrue(runCatching { CatalogApproval(listOf(rule, rule)) }.isFailure)
        val unknown = rule.copy(operation = "unknown")
        assertTrue(runCatching { open(grants = listOf(unknown), requested = listOf(unknown)) }.isFailure)
    }
}
