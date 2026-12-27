package com.lladlam.melox.playback

import android.net.Uri
import com.lladlam.melox.core.music.model.*
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class LegacyTrackLocatorGoldenTest {
    private fun row(source: MusicSource, value: String, meta: ProviderTrackMetadata) =
        MusicTrack(MusicResourceId(source,value),"T",listOf(MusicArtistRef(name="A"),MusicArtistRef(name="B")),
            durationMs=7,providerMetadata=meta)
    private fun golden(track: MusicTrack, suffix: String, decoded: ProviderTrackMetadata) {
        val uri = LegacyTrackLocator.uriForTrack(track,AudioQualityTier.High)
        val expected = "melox://track/${track.id.sourceId.value}/${Uri.encode(track.id.value)}?qualityTier=High&trackTitle=T&trackArtists=A%1FB&trackDurationMs=7$suffix"
        assertEquals(expected,uri.toString())
        val stored=Uri.parse(expected)
        val source=SourceId.parse(stored.pathSegments[0])!!
        assertEquals(decoded,LegacyTrackLocator.decode(stored,MusicResourceId(source,stored.pathSegments[1])))
    }
    @Test fun nativeFamiliesAndEmptyMetadata() {
        val qq=ProviderTrackMetadata.QQMusic("s","M/7",11)
        golden(row(MusicSource.QQMusic,"s",qq),"&qqMediaMid=M%2F7&qqNumericId=11",qq)
        for (source in listOf(MusicSource.Kugou,MusicSource.KugouLite)) {
            val m=ProviderTrackMetadata.Kugou("abc",8,"x y")
            golden(row(source,"abc",m),"&kgAlbumAudioId=8&kgAlbumId=x%20y",m)
        }
        golden(row(MusicSource.Netease,"42",ProviderTrackMetadata.Empty),"",ProviderTrackMetadata.Netease(42))
        golden(row(MusicSource.Kuwo,"8",ProviderTrackMetadata.Empty),"",ProviderTrackMetadata.Kuwo(8))
        golden(row(MusicSource.Bilibili,"BVexample:8",ProviderTrackMetadata.Empty),"",ProviderTrackMetadata.Bilibili("BVexample",8))
        for (source in listOf(MusicSource.Jellyfin,MusicSource.Qishui,MusicSource.YouTubeMusic))
            golden(row(source,"x",ProviderTrackMetadata.YouTube("x")),"",ProviderTrackMetadata.Empty)
    }
    @Test fun appleAndLocalPayloadsAreOpaqueIncludingEscapes() {
        val preview="https://example.invalid/p?a=x&b=2"
        golden(row(MusicSource.AppleMusic,"a",ProviderTrackMetadata.AppleMusic("a","",preview)),
            "&appleStorefront=&applePreviewUrl=https%3A%2F%2Fexample.invalid%2Fp%3Fa%3Dx%26b%3D2",ProviderTrackMetadata.AppleMusic("a","us",preview))
        val local="content://example.invalid/tree/fake%2Fdir/document/fake%3At"
        golden(row(MusicSource.Local,"k",ProviderTrackMetadata.Local(local,"k")),
            "&localContentUri=content%3A%2F%2Fexample.invalid%2Ftree%2Ffake%252Fdir%2Fdocument%2Ffake%253At",ProviderTrackMetadata.Local(local,"k"))
    }
    @Test fun importedPayloadEncodesByActualMetadataButDecodesByStoredSource() {
        val s=ProviderTrackMetadata.Spotify("other","ab-1")
        golden(row(MusicSource.Netease,"42",s),"&spotifyTitle=T&spotifyArtists=A%1FB&spotifyDurationMs=7&spotifyIsrc=ab-1",ProviderTrackMetadata.Netease(42))
        golden(row(MusicSource.Spotify,"s",ProviderTrackMetadata.QQMusic("old","mid",null)),"&qqMediaMid=mid",ProviderTrackMetadata.Spotify("s",null))
        golden(row(MusicSource.Spotify,"s",s),"&spotifyTitle=T&spotifyArtists=A%1FB&spotifyDurationMs=7&spotifyIsrc=ab-1",s.copy(trackId="s"))
    }
    @Test fun blankOptionalFieldsBadNumericAndRepeatedQueriesUseHistoricalFirstValue() {
        val uri=Uri.parse("melox://track/qq_music/s?qqMediaMid=&qqMediaMid=ignored&qqNumericId=NaN")
        assertEquals(ProviderTrackMetadata.QQMusic("s",null,null),LegacyTrackLocator.decode(uri,MusicResourceId(MusicSource.QQMusic,"s")))
        for (source in listOf(MusicSource.Netease,MusicSource.Kuwo,MusicSource.Bilibili))
            assertThrows(IOException::class.java) { LegacyTrackLocator.decode(uri,MusicResourceId(source,"bad")) }
    }
    @Test fun dynamicEnvelopeKeepsSourceAndEscapedResourceWithoutLegacyDecoderFallback() {
        val id=MusicResourceId(SourceId.parse("plugin:org.example.fixture")!!,"x/y %")
        val track=MusicTrack(id,"歌曲 #1",listOf(MusicArtistRef(name="artist")),providerMetadata=ProviderTrackMetadata.Empty)
        val uri=Uri.parse(LegacyTrackLocator.uriForTrack(track,AudioQualityTier.Standard).toString())
        assertEquals(listOf(id.sourceId.value,id.value),uri.pathSegments)
        val saved=MeloXTrackJson.decode(org.json.JSONObject(uri.getQueryParameter("standardTrack")!!))
        assertEquals(id,saved?.id)
        assertEquals(track.title,saved?.title)
        assertThrows(IllegalStateException::class.java) { LegacyTrackLocator.decode(uri,id) }
    }
}
