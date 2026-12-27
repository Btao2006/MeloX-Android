package com.lladlam.melox.core.download

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ProviderDownloadIndexCodecTest {
    @Test fun futureRowsAndFieldsSurviveUpdatingAnotherSourceWithSameResourceId() {
        val old = JSONArray("""[{"source":"plugin:org.example.one","id":"same","title":"Old","future":{"keep":true}},
            {"source":"future:unsupported","id":"same","opaque":[1,2]},"opaque-row",
            {"source":"plugin:org.example.two","id":"same","title":"Other"}]""")
        val update = JSONArray().put(JSONObject("""{"source":"plugin:org.example.one","id":"same","title":"New"}"""))
        val merged = ProviderDownloadIndexCodec.merge(old, update, emptySet())
        assertEquals(4, merged.length())
        assertEquals("New", merged.getJSONObject(0).getString("title"))
        assertTrue(merged.getJSONObject(0).getJSONObject("future").getBoolean("keep"))
        assertEquals(old.getJSONObject(1).toString(), merged.getJSONObject(1).toString())
        assertEquals("opaque-row", merged.getString(2))
        assertEquals("Other", merged.getJSONObject(3).getString("title"))
    }

    @Test fun onlyExplicitRemovalDropsAnUnavailableSavedRecord() {
        val old = JSONArray("""[{"source":"plugin:org.example.one","id":"a","fileName":"missing.audio"},
            {"source":"plugin:org.example.two","id":"a","future":true}]""")
        assertEquals(2, ProviderDownloadIndexCodec.merge(old, JSONArray(), emptySet()).length())
        val merged = ProviderDownloadIndexCodec.merge(old, JSONArray(), setOf(ProviderDownloadIndexCodec.key("plugin:org.example.one","a")))
        assertEquals(1, merged.length())
        assertEquals("plugin:org.example.two", merged.getJSONObject(0).getString("source"))
    }

    @Test fun legacyColonAliasesCannotOverwriteOrRemoveOneAnother() {
        val rows = JSONArray("""[{"source":"plugin","id":"org.example.one:a"},{"source":"plugin:org.example.one","id":"a"}]""")
        val key = ProviderDownloadIndexCodec.key("plugin","org.example.one:a")
        val result = ProviderDownloadIndexCodec.merge(rows, JSONArray(), setOf(key))
        assertEquals("plugin:org.example.one", result.getJSONObject(0).getString("source"))
        rows.put(rows.getJSONObject(0))
        assertTrue(runCatching { ProviderDownloadIndexCodec.merge(rows, JSONArray(), setOf(key)) }.isFailure)
    }

    @Test fun sharedPathsUrisOrUnknownRowsCannotAuthorizeClearingARetry() {
        val a = JSONObject().put("source","plugin.one").put("id","x").put("fileName","a.audio").put("storageUri","content://documents/1")
        val key = ProviderDownloadIndexCodec.key("plugin.one","x")
        fun owners(vararg extra: Any) = JSONArray().put(a).apply { extra.forEach { put(it) } }
        fun verify(rows: JSONArray) = ProviderDownloadIndexCodec.uniqueOwner(rows,key,"a.audio","content://documents/1")
        assertTrue(verify(owners()))
        assertFalse(verify(owners("opaque")))
        assertFalse(verify(owners(JSONObject(a.toString()).put("id","y"))))
        assertFalse(verify(owners(JSONObject(a.toString()).put("id","y").put("fileName","b.audio"))))
        assertFalse(verify(owners(JSONObject(a.toString()).put("id","y").put("storageUri",""))))
        assertFalse(verify(owners(JSONObject(a.toString()).put("fileName","b.audio"))))
    }

    @Test fun legacyLyricsNeverCrossColonAliasesOrSharedFileStems() {
        fun row(source:String, id:String, file:String) = JSONObject().put("source", source).put("id",id).put("fileName",file)
        val one = row("plugin","org.one:x","x.audio")
        val rows = JSONArray().put(one)
        assertEquals(mapOf(ProviderDownloadIndexCodec.key("plugin","org.one:x") to "plugin:org.one:x"), ProviderDownloadIndexCodec.legacyLyricOwners(rows))
        rows.put(row("plugin:org.one","x","y.audio"))
        assertTrue(ProviderDownloadIndexCodec.legacyLyricOwners(rows).isEmpty())
        assertTrue(ProviderDownloadIndexCodec.legacyLyricOwners(JSONArray().put(one).put(row("a","b","x.mp3"))).isEmpty())
    }
}
