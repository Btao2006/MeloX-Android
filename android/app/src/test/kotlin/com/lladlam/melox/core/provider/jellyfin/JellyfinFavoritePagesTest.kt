package com.lladlam.melox.core.provider.jellyfin

import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class JellyfinFavoritePagesTest {
    @Test fun importsTheActualFavoritesFromMultiplePagesInLegacyIdentity() = runBlocking {
        val requests = mutableListOf<Int>()
        val tracks = readJellyfinFavoritePages({ true }, { parameters ->
            assertEquals("Audio", parameters["IncludeItemTypes"])
            assertEquals("true", parameters["IsFavorite"])
            assertEquals("true", parameters["EnableUserData"])
            val start = parameters.getValue("StartIndex").toInt()
            requests += start
            page(start until minOf(start + 100, 102), 102)
        }, ::track)
        assertEquals(listOf(0, 100), requests)
        assertEquals((0 until 102).map { MusicResourceId(MusicSource.Jellyfin, "item-$it") }, tracks.map { it.id })
    }

    @Test fun nonFavoriteOrIncompleteResponseDoesNotReturnPartialImport() = runBlocking {
        val errors = listOf(
            page(0..2, 4),
            page(0..2, 3, lastIsFavorite = false),
        )
        for (response in errors) {
            val result = runCatching { readJellyfinFavoritePages({ true }, { response }, ::track) }
            assertTrue(result.exceptionOrNull() is IllegalArgumentException)
        }
    }

    @Test fun accountSwitchOnSecondPageFailsWithoutReturningFirstPage() = runBlocking {
        var sameAccount = true
        val result = runCatching {
            readJellyfinFavoritePages({ sameAccount }, { query ->
                if (query["StartIndex"] == "0") page(0..99, 101)
                else page(100..100, 101).also { sameAccount = false }
            }, ::track)
        }
        assertTrue(result.exceptionOrNull() is IllegalStateException)
    }

    private fun track(item: JSONObject): MusicTrack =
        MusicTrack(MusicResourceId(MusicSource.Jellyfin, item.getString("Id")), "Fixture", emptyList())

    private fun page(items: IntRange, total: Int, lastIsFavorite: Boolean = true) = JSONObject()
        .put("TotalRecordCount", total)
        .put("Items", JSONArray(items.map { i ->
            JSONObject().put("Id", "item-$i")
                .put("UserData", JSONObject().put("IsFavorite", lastIsFavorite || i != items.last))
        }))
}
