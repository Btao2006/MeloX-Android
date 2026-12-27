package com.lladlam.melox.core.plugin

import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.provider.spotify.SpotifyLibrespotPlayback
import com.lladlam.melox.core.provider.spotify.SpotifySession
import com.spotify.metadata.Metadata
import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReviewedSpotifyMediaTest {
    @get:Rule val temp = TemporaryFolder()
    private val id = "AbCdEfGhIjKlMnOpQrStUv"
    private val other = "1234567890123456789012"
    private val track = MusicTrack(MusicResourceId(ReviewedSpotifyMedia.binding.source,id), "Track", emptyList())

    @Test fun onlyTheSameSpotifyTrackCanResolveThroughTheNativeEngine() {
        val reference = JSONObject().put("type","nativeAccountMedia").put("id",id)
        ReviewedSpotifyMedia.checkReference(track,reference,"resolvePlayback")
        ReviewedSpotifyMedia.checkReference(track,reference,"resolveDownload")
        assertThrows(IllegalArgumentException::class.java) {
            ReviewedSpotifyMedia.checkReference(track,JSONObject(reference.toString()).put("id",other),"resolveDownload")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ReviewedSpotifyMedia.checkReference(track,JSONObject(reference.toString()).put("url","file:///untrusted"),"resolvePlayback")
        }
    }

    @Test fun importedTokensAndSwitchedOrExpiredNativeAccountsCannotOpenTheFile() {
        val session = SpotifySession(accessToken = "fixture-token", expiresAtEpochMs = 1000, accountId = "account-one")
        val owned = PluginPackageTrust.sha256(session.accountId.toByteArray())
        assertTrue(ReviewedSpotifyMedia.acceptsLinked(session,"fixture-token",owned,500))
        assertFalse(ReviewedSpotifyMedia.acceptsLinked(session,"fixture-token",null,500))
        assertFalse(ReviewedSpotifyMedia.acceptsLinked(session,"different-token",owned,500))
        assertFalse(ReviewedSpotifyMedia.acceptsLinked(session.copy(accountId="account-two"),"fixture-token",owned,500))
        assertFalse(ReviewedSpotifyMedia.acceptsLinked(session,"fixture-token",owned,1000))
    }

    @Test fun exactFileIdentityIncludesAccountTrackAndRequestedQuality() {
        val root = temp.newFolder("tracks")
        val account = "account-one"
        val directory = File(root,SpotifyLibrespotPlayback.scopedCacheKey(account)).apply { mkdir() }
        val file = File(directory,SpotifyLibrespotPlayback.cacheFileName(id, AudioQualityTier.Standard)).apply { writeText("fixture") }
        assertTrue(ReviewedSpotifyMedia.exactCacheFile(root,file,account,id,AudioQualityTier.Standard))
        assertFalse(ReviewedSpotifyMedia.exactCacheFile(root,file,"account-two",id,AudioQualityTier.Standard))
        assertFalse(ReviewedSpotifyMedia.exactCacheFile(root,file,account,other,AudioQualityTier.Standard))
        assertFalse(ReviewedSpotifyMedia.exactCacheFile(root,file,account,id,AudioQualityTier.High))
    }

    @Test fun nativeEngineSelectsOnlyExistingRepresentationsWithinTheRequestedTier() {
        fun film(format: Metadata.AudioFile.Format) = Metadata.AudioFile.newBuilder().setFormat(format).buildPartial()
        val standard = film(Metadata.AudioFile.Format.OGG_VORBIS_160)
        val high = film(Metadata.AudioFile.Format.OGG_VORBIS_320)
        val low = film(Metadata.AudioFile.Format.OGG_VORBIS_96)
        assertSame(standard,SpotifyLibrespotPlayback.pickFormat(listOf(high,low,standard),AudioQualityTier.Standard))
        assertSame(high,SpotifyLibrespotPlayback.pickFormat(listOf(low,high,standard),AudioQualityTier.Lossless))
        assertNull(SpotifyLibrespotPlayback.pickFormat(listOf(high),AudioQualityTier.Standard))
    }
}
