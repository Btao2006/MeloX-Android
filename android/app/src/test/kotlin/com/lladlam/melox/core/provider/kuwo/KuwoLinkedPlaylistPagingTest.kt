package com.lladlam.melox.core.provider.kuwo

import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.model.MusicSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class KuwoLinkedPlaylistPagingTest {
    private val plugin = requireNotNull(SourceId.parse("plugin:org.melox.kuwo"))
    private val library = (1..230).map { MusicPlaylistSummary(MusicResourceId(plugin, it.toString()), "Playlist $it") }

    private val validId: (String) -> Boolean = { it.toLongOrNull()?.let { id -> id > 0 } == true }

    @Test fun switchesToAlignedWirePagesWithoutLosingTheRequestedAbsoluteOffset() = runBlocking {
        val calls = mutableListOf<Pair<Int, Int>>()
        suspend fun read(number: Int) = readKuwoLinkedPlaylists(plugin, validId, number, 101) { page, size ->
            calls += page to size
            MusicPage(library.drop((page - 1) * size).take(size), page, size, library.size.toLong())
        }
        val second = read(2)
        assertEquals(listOf(2 to 100, 3 to 100), calls)
        assertEquals(library.subList(101, 202).map { it.id.value }, second.items.map { it.id.value })
        assertTrue(second.items.all { it.id.sourceId.builtIn == MusicSource.Kuwo && it.isEditable == null })
        assertEquals(2, second.page)
        assertEquals(101, second.pageSize)
        assertTrue(second.hasMore)
        val third = read(3)
        assertEquals(library.drop(202).map { it.id.value }, third.items.map { it.id.value })
        assertFalse(third.hasMore)
    }

    @Test fun doesNotTreatAnIncompleteProviderPageAsAnAuthoritativeLibrary() {
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                readKuwoLinkedPlaylists(plugin, validId, 1, 101) { page, size ->
                    MusicPage(library.take(50), page, size, library.size.toLong(), false)
                }
            }
        }
    }

    @Test fun refusesToRelabelAnIdFromAnotherSource() {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                readKuwoLinkedPlaylists(plugin, validId, 1, 1) { page, size ->
                    val row = library.first().copy(id = MusicResourceId(MusicSource.QQMusic, "1"))
                    MusicPage(listOf(row), page, size, 1)
                }
            }
        }
    }
}
