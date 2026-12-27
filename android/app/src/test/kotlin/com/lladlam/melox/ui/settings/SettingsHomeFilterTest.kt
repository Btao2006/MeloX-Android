package com.lladlam.melox.ui.settings

import com.lladlam.melox.core.music.model.MusicSource
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsHomeFilterTest {
    private fun SettingsHomeFilter.card(source: MusicSource?, services: String? = "Music services") = showsCard(
        source = source,
        serviceTitle = services,
        pluginSubtitle = if (source == null) "Example Radio" else null,
        accountTitle = "Account",
        loginTitle = "Sign in to ${source?.displayName}",
        neteaseKeywords = "NetEase account sign in login user",
    )

    @Test fun accountOnlyMatchSuppressesEmptyState() {
        val filter = SettingsHomeFilter("  NeTEase  ")
        assertTrue(filter.card(MusicSource.Netease))
        assertFalse(filter.showEmpty(hasCard = true, hasSections = false))
        assertFalse(filter.showEmpty(hasCard = false, hasSections = true))
        assertTrue(filter.showEmpty(hasCard = false, hasSections = false))
    }

    @Test fun loginAndSourceKeywordsFollowTheVisibleAccount() {
        assertTrue(SettingsHomeFilter("spotify").card(MusicSource.Spotify))
        assertTrue(SettingsHomeFilter("Sign IN").card(MusicSource.QQMusic))
        assertFalse(SettingsHomeFilter("NetEase").card(MusicSource.QQMusic))
        assertFalse(SettingsHomeFilter("login").card(MusicSource.Local))
        assertFalse(SettingsHomeFilter("login").card(MusicSource.Jellyfin))
    }

    @Test fun serviceAndPluginNamesMatchOnlyVisibleRows() {
        val services = SettingsHomeFilter("services")
        assertTrue(services.card(MusicSource.Local))
        assertFalse(services.card(MusicSource.Local, services = null))
        assertFalse(services.card(MusicSource.Netease, services = null))
        assertTrue(SettingsHomeFilter("example RADIO").card(null))
        assertFalse(SettingsHomeFilter("NetEase").card(null))
    }

    @Test fun whitespaceDoesNotTriggerSearchAndKeywordsIgnoreCase() {
        val blank = SettingsHomeFilter("  \n ")
        assertFalse(blank.active)
        assertFalse(blank.showEmpty(hasCard = false, hasSections = false))
        assertTrue(SettingsHomeFilter("  YrC ").matches("歌词", "翻译", "Apple Music EVA YRC"))
        assertTrue(SettingsHomeFilter("系统歌词").matches("系统歌词显示"))
        assertFalse(SettingsHomeFilter("xyz").matches(null, "歌词"))
    }
}
