package com.lladlam.melox.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MeloXArtworkThumbnailTest {
    @Test
    fun heroAndListHaveDistinctUrlsWithoutChangingSignedOrLocalSources() {
        val base = "https://p1.music.126.net/cover.jpg"
        val hero = "$base?param=1024y1024"
        assertEquals(base, originalCoverUrl(hero))
        assertEquals("$base?param=160y160", thumbnailUrl(hero, 128))
        assertEquals("$base?param=480y480", thumbnailUrl(hero, 950))
        val signed = "$hero&token=abc"
        assertEquals(signed, originalCoverUrl(signed))
        assertNull(thumbnailUrl(signed, 100))
        assertEquals("content://media/1", originalArtwork("content://media/1"))
        assertEquals("melox-plugin-image://cover", originalArtwork("melox-plugin-image://cover"))
    }

    @Test
    fun choosesProviderSizedVariants() {
        assertEquals("https://p1.music.126.net/cover.jpg?param=160y160",
            thumbnailUrl("https://p1.music.126.net/cover.jpg?param=500y500", 120))
        assertEquals("https://y.qq.com/music/photo_new/T002R150x150M000id.jpg?max_age=10",
            thumbnailUrl("https://y.qq.com/music/photo_new/T002R300x300M000id.jpg?max_age=10", 144))
        assertEquals("https://is1-ssl.mzstatic.com/images/320x320bb.jpg",
            thumbnailUrl("https://is1-ssl.mzstatic.com/images/800x800bb.jpg", 216))
        assertEquals("https://lh3.googleusercontent.com/id=w160-h90-l90-rj",
            thumbnailUrl("https://lh3.googleusercontent.com/id=w640-h360-l90-rj", 120))
        assertEquals("https://i0.hdslb.com/bfs/archive/id.jpg@160w.webp",
            thumbnailUrl("https://i0.hdslb.com/bfs/archive/id.jpg", 120))
    }

    @Test
    fun keepsSmallSignedAndUnknownUrls() {
        assertNull(thumbnailUrl("https://p1.music.126.net/cover.jpg?param=100y100", 120))
        assertNull(thumbnailUrl("https://p1.music.126.net/cover.jpg?token=abc", 120))
        assertNull(thumbnailUrl("https://p1.music.126.net.example.org/cover.jpg", 120))
        assertEquals("melox-plugin-image://cover", thumbnailArtwork("melox-plugin-image://cover"))
    }
}
