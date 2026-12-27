package com.lladlam.melox.ui.settings

import com.lladlam.melox.core.music.model.MusicSource

/** The account/service card is a search result too, even though it isn't a SettingsSection. */
internal class SettingsHomeFilter(text: String) {
    val query = text.trim()
    val active = query.isNotEmpty()

    fun matches(vararg fields: String?): Boolean =
        !active || fields.any { it?.contains(query, ignoreCase = true) == true }

    fun showsCard(
        source: MusicSource?,
        serviceTitle: String?,
        pluginSubtitle: String?,
        accountTitle: String,
        loginTitle: String,
        neteaseKeywords: String,
    ): Boolean = when (source) {
        null -> matches(serviceTitle, pluginSubtitle)
        MusicSource.Local, MusicSource.Jellyfin -> serviceTitle != null && matches(serviceTitle, accountTitle)
        else -> matches(serviceTitle, accountTitle, loginTitle, source.displayName,
            neteaseKeywords.takeIf { source == MusicSource.Netease })
    }

    fun showEmpty(hasCard: Boolean, hasSections: Boolean): Boolean = active && !hasCard && !hasSections
}
