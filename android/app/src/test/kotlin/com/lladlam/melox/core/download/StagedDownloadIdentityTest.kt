package com.lladlam.melox.core.download

import com.lladlam.melox.core.music.model.SourceId
import org.json.*
import org.junit.Assert.*
import org.junit.Test

class StagedDownloadIdentityTest {
    private val a = StagedDownloadIdentity.Key(SourceId.parse("plugin")!!, "org.example.one:item", StagedDownloadIdentity.Role.Audio)
    private val b = StagedDownloadIdentity.Key(SourceId.parse("plugin:org.example.one")!!, "item", StagedDownloadIdentity.Role.Audio)
    private val name = "0".repeat(64) + ".audio"
    private fun row(k: StagedDownloadIdentity.Key) = JSONObject().put("source", k.source.value).put("id", k.resource).put("fileName", name)
    private fun check(index: JSONArray, tasks: JSONArray = JSONArray()) = StagedDownloadIdentity.inspect(a, index, tasks, true)
    @Test fun v2SeparatesAliasesAndRolesAndRejectsDowngrade() {
        val keys = listOf(a,b,a.copy(resource="列/:%")).flatMap { k -> StagedDownloadIdentity.Role.entries.map { k.copy(role=it) } }
        assertEquals(keys.size, keys.map { it.encode() }.distinct().size)
        keys.forEach { assertEquals(it, StagedDownloadIdentity.decode(it.encode())) }
        listOf("plugin:org.example.one:item", a.encode().replace("/audio/", "/unknown/"), a.encode().replace("%3A","%3a"), a.encode().replace("/v2/","/v3/")).forEach { assertNull(StagedDownloadIdentity.decode(it)) }
    }
    @Test fun readsExistingRecordedNameWithoutChangingSnapshot() {
        val rows = JSONArray().put(row(a)); val raw=rows.toString()
        assertEquals(StagedDownloadIdentity.Finding.RecordedLocalAudio(name), check(rows))
        assertEquals(raw, rows.toString())
        assertEquals(StagedDownloadIdentity.Finding.NotRecorded, check(JSONArray()))
        assertEquals(StagedDownloadIdentity.Finding.Unverified, StagedDownloadIdentity.inspect(a, rows, JSONArray(), false))
        assertEquals(StagedDownloadIdentity.Finding.Unverified, StagedDownloadIdentity.inspect(a.copy(role=StagedDownloadIdentity.Role.Lyrics), rows, JSONArray(), true))
    }
    @Test fun ambiguousIndexAndTaskOwnersAreNotAssigned() {
        for(other in listOf(b,a,a.copy(resource="other"))) {
            assertEquals(StagedDownloadIdentity.Finding.Ambiguous, check(JSONArray().put(row(a)).put(row(other))))
        }
        assertEquals(StagedDownloadIdentity.Finding.Ambiguous, check(JSONArray().put(row(a)),JSONArray().put(row(b).put("track",row(b)))))
    }
    @Test fun opaqueInvalidOrExternallyStoredRecordsNeedReview() {
        for(x in listOf<Any>("future",row(a).put("id",9),row(a).put("fileName","../bad"),row(a).put("storageUri","content://example/file"),row(a).put("track",row(b)))) {
            assertEquals(StagedDownloadIdentity.Finding.Unverified, check(JSONArray().put(x)))
        }
    }
}
