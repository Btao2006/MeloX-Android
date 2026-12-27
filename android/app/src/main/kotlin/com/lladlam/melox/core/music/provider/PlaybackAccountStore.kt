package com.lladlam.melox.core.music.provider

import android.content.Context
object PlaybackAccountStore {
    private const val PreferencesName = "melox_playback_account"
    private const val Enabled = "enabled"

    fun isEnabled(context: Context): Boolean = context.applicationContext
        .getSharedPreferences(PreferencesName, Context.MODE_PRIVATE).getBoolean(Enabled, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)
            .edit().putBoolean(Enabled, enabled).apply()
        if (!enabled) clear(context)
    }

    fun clear(context: Context) = legacyProviderCatalog.clearPlaybackAccounts(context)
}

internal fun <T> selectPlaybackSession(enabled: Boolean, playback: T, main: T, isValid: (T) -> Boolean): T =
    playback.takeIf { enabled && isValid(it) } ?: main
