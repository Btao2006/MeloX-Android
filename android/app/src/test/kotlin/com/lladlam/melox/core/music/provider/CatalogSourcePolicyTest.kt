package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.*
import org.junit.Assert.*
import org.junit.Test

class CatalogSourcePolicyTest {
    private fun row(id: SourceId) = MusicTrack(MusicResourceId(id,"id"),"song",listOf(MusicArtistRef(name="artist")),
        durationMs=120000L, availability=TrackAvailability.Playable)
    @Test fun historicalWeightsAndPickerMembershipAreIndependent() {
        val apple=row(SourceId.fromBuiltIn(MusicSource.AppleMusic))
        val qq=row(SourceId.fromBuiltIn(MusicSource.QQMusic))
        val dynamic=row(SourceId.parse("plugin:org.example.qq")!!)
        val result = TrackAggregation.aggregate(listOf(qq,dynamic,apple)).single()
        assertEquals(listOf(apple,qq,dynamic),result.candidates.map { it.track })
        val score = result.candidates.associate { it.track to it.totalScore }
        assertEquals(3,score.getValue(apple)-score.getValue(dynamic)); assertEquals(2,score.getValue(qq)-score.getValue(dynamic))
        val matched = PlaybackTrackMatcher.rank(dynamic,listOf(apple,qq),MusicSource.Local)
        assertEquals(listOf(qq,apple),matched.map{it.candidate})
        assertEquals(listOf(MusicSource.AppleMusic),MusicSource.entries.filterNot { it.catalogPolicy.visibleInPicker })
        assertEquals(0,dynamic.id.sourceId.catalogPolicy.recordingMatchBonus)
    }
    @Test fun unknownAndPluginIdentitiesKeepInputOrderWhenScoresTie() {
        val rows=listOf("plugin:org.melox.apple","future_source","spotify").map { row(SourceId.parse(it)!!) }
        assertEquals(rows,TrackAggregation.aggregate(rows).single().candidates.map { it.track })
    }
}
