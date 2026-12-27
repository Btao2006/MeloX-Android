package com.lladlam.melox.core.download

import com.lladlam.melox.core.audio.MusicQuality
import com.lladlam.melox.core.model.SearchSong
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadResumeTest {
    private val paused = MeloXActiveDownload(
        SearchSong(1L, "Song", "Artist", "Album", artworkUrl = null),
        MusicQuality.Standard,
    )
    private val pending = mutableMapOf(1L to paused)

    private fun resumeTwice(expected: Int, duringCleanup: () -> Unit) = runBlocking {
        val previous = Job()
        var starts = 0
        val requests = List(2) {
            launch(start = CoroutineStart.UNDISPATCHED) {
                resumeAfterCleanup(previous, paused, pending) {
                    pending.remove(it.song.id)
                    starts++
                }
            }
        }
        assertEquals(0, starts)
        duringCleanup()
        previous.complete()
        requests.forEach { it.join() }
        assertEquals(expected, starts)
    }

    @Test fun repeatedResumeStartsOnceAfterCleanup() = resumeTwice(1) {}
    @Test fun cancelInvalidatesResume() = resumeTwice(0) { pending.clear() }
    @Test fun laterPauseInvalidatesResume() = resumeTwice(0) { pending[1L] = paused.copy() }
}
