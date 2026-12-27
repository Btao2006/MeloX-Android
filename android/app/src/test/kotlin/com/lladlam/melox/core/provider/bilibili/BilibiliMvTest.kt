package com.lladlam.melox.core.provider.bilibili

import org.junit.Assert.*
import org.junit.Test

class BilibiliMvTest {
    @Test fun durationAndVisualAlternatives() {
        assertEquals(185000L, mvDuration("185"))
        assertEquals(185000L, mvDuration("03:05"))
        assertEquals(3785000L, mvDuration("1:03:05"))
        assertNull(mvDuration("03:70"))
        assertNull(mvDuration("03:x:05"))
        fun score(name: String, author: String = "") = mvMatchScore("夜曲", "周杰伦", 185000, name, 186000, author)
        assertNotNull(score("夜曲 Official MV", "周杰伦"))
        assertNotNull(score("周杰伦 夜曲 Visualizer"))
        assertNull(score("夜曲 MV", "其他歌手"))
        assertNull(score("周杰伦 夜曲 现场 歌词版"))
        assertTrue(score("周杰伦 夜曲 MV")!! > score("周杰伦 夜曲 歌词版")!!)
    }

    @Test fun requiresSongArtistVersionAndDuration() {
        fun score(name: String, ms: Long = 210000L) = mvMatchScore("夜曲", "周杰伦", 210000L, name, ms)
        assertNotNull(score("周杰伦《夜曲》官方MV"))
        assertNull(score("周杰伦《夜曲》MV 现场"))
        assertNull(score("周杰伦《夜曲》翻唱 MV"))
        assertNull(score("周杰伦 夜曲"))
        assertNull(score("其他歌手 夜曲 MV"))
        assertNull(score("周杰伦 夜曲 MV", 217000L))
        assertTrue(score("周杰伦 夜曲 官方MV", 211000L)!! > score("周杰伦 夜曲 MV")!!)
    }

    @Test fun officialVersionAllowsSmallIntroButRejectsWrongEdit() {
        fun score(name: String, ms: Long) = mvMatchScore("Song (feat. Bob)", "Alice, Bob", 210000, name, ms)
        assertNotNull(score("Alice Song Official Video", 214000))
        assertNull(score("Alice Song MV", 214000))
        assertNull(score("Alice Song Official Video Live", 210000))
        assertNull(score("Alice Song Official Video", 220000))
    }

    @Test fun refreshReusesOnlyTheSamePartTrackPathAndEncoding() {
        fun key(host: String = "a", sig: String = "secret", part: Long = 71L, path: String = "a.m4s",
                format: String = "64:avc", audio: Boolean = false): String {
            val track = MvStream("https://$host.bilivideo.com/$path?token=$sig", format)
            return BilibiliMv("BV1234567890", part, track, track).cacheKey(audio)
        }
        assertEquals(key(), key(host = "b", sig = "renewed"))
        assertFalse(key().contains("secret") || key().contains("?"))
        assertNotEquals(key(), key(part = 72L))
        assertNotEquals(key(), key(path = "b.m4s"))
        assertNotEquals(key(), key(format = "32:avc"))
        assertNotEquals(key(), key(audio = true))
    }

    @Test fun shortestDeadlineWinsAndExpiredSignedUrlsAreNotReused() {
        val video = MvStream("https://cdn.bilivideo.com/1.m4s?deadline=400", "v")
        val audio = MvStream("https://cdn.bilivideo.com/2.m4s?expires=160", "a")
        val mv = BilibiliMv("BV1234567890", 42L, video, audio, 10_000L)
        assertTrue(mv.reusable(129_999L))
        assertFalse(mv.reusable(130_000L))
        assertFalse(mv.reusable(1L))
        assertFalse(BilibiliMv("BV1234567890", 42L, video, audio, 180_000L).reusable(180_001L))
    }

    @Test fun onlyAllowsSecureOfficialVideoLinks() {
        val valid = "https://upos.example.bilivideo.com/video.m4s?deadline=123"
        assertEquals(valid, mvCdnUrl(valid))
        assertNull(mvCdnUrl("http://upos.bilivideo.com/video.m4s"))
        assertNull(mvCdnUrl("https://bilivideo.com.example.org/video.m4s"))
        assertNull(mvCdnUrl("https://user:pass@upos.bilivideo.com/video.m4s"))
    }
}
