package com.lladlam.melox.core.plugin

import com.lladlam.melox.core.provider.kugou.KugouLinkedIdentity
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.provider.kugou.KugouPlatform
import com.lladlam.melox.core.provider.kugou.KugouSession
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ReviewedKugouLibraryTest {
    private val id = "9007199254741001"

    @Test fun onlyTheOriginalGlobalCollectionIsAccepted() {
        val request = ReviewedKugouLibrary.request(JSONArray().put(id).put(2).put(27))
        assertEquals(27L, request.start)
        assertEquals(54L, request.end)
        assertEquals(0L, request.firstWire)
        val info = JSONObject("""{"data":[{"global_collection_id":"19","listid":"$id"},{"global_collection_id":"$id","listid":"21"}]}""")
        assertEquals("21", ReviewedKugouLibrary.matchSummary(info, request.id).getString("listid"))
        assertThrows(IllegalStateException::class.java) { ReviewedKugouLibrary.matchSummary(info, "21") }
        assertThrows(IllegalArgumentException::class.java) { ReviewedKugouLibrary.request(JSONArray().put(id).put(2).put(27).put("override")) }
    }

    @Test fun rejectsForeignOwnersAndKeepsPositionalMembers() {
        val reply = JSONObject("""{"userid":"70","data":{"global_collection_id":"$id","total":2,"files":[{"hash":"A"},{"hash":"A"}]}}""")
        ReviewedKugouLibrary.verifyAccount(reply, 70)
        assertThrows(IllegalStateException::class.java) { ReviewedKugouLibrary.verifyAccount(reply, 71) }
        assertThrows(IllegalStateException::class.java) { ReviewedKugouLibrary.files(reply, "21") }
        val batch = ReviewedKugouLibrary.files(reply, id)
        assertEquals(2L, batch.total)
        assertEquals(listOf("A", "A"), batch.rows.map { it.getString("hash") })
    }

    @Test fun standardAndLiteScopesAreDistinctAndExpireOnACredentialChange() {
        val standard = KugouSession("test-account", 70, "", 0, "test-dfid", "test-mid", "", "", "", "")
        val lite = standard.copy(platform = KugouPlatform.Lite)
        val fields=mapOf("userid" to "70","token" to standard.token,"mid" to standard.mid,"dfid" to standard.dfid)
        assertTrue(KugouLinkedIdentity.matchesKugouGrant(MusicSource.Kugou,standard,fields))
        assertFalse(KugouLinkedIdentity.matchesKugouGrant(MusicSource.KugouLite,standard,fields))
        assertFalse(KugouLinkedIdentity.matchesKugouGrant(MusicSource.Kuwo,standard,fields))
        assertFalse(KugouLinkedIdentity.matchesKugouGrant(MusicSource.Kugou,standard.copy(token="rotated"),fields))
        assertNull(KugouLinkedIdentity.kugouScope(MusicSource.Kuwo,standard))
        assertNotEquals(KugouLinkedIdentity.kugouScope(MusicSource.Kugou, standard), KugouLinkedIdentity.kugouScope(MusicSource.KugouLite, lite))
        assertNull(KugouLinkedIdentity.kugouScope(MusicSource.KugouLite, standard))
        assertNotEquals(KugouLinkedIdentity.kugouScope(MusicSource.Kugou, standard), KugouLinkedIdentity.kugouScope(MusicSource.Kugou, standard.copy(token = "rotated")))
    }
}
