package com.lladlam.melox.core.music.provider

import android.content.Context
import com.lladlam.melox.core.music.model.MusicSource

/** Native compatibility account facade. Installed plugin accounts stay in the plugin account area. */
class ProviderAccountManager internal constructor(context: Context, override: SourceAccountLifecycle?) {
    constructor(context: Context) : this(context, null)
    private val app = context.applicationContext
    private val accounts = ProviderAccountDirectory({ legacyProviderCatalog.account(app, it) }, override)

    data class AccountState(val source: MusicSource, val loggedIn: Boolean, val accountId: String? = null)

    fun state(source: MusicSource): AccountState = accounts.read(source).let { AccountState(source,it.loggedIn,it.accountId) }
    fun allStates(): List<AccountState> = MusicSource.entries.map(::state)
    fun logout(source: MusicSource) = accounts.clear(source)
    fun prepareAccountSwitch(source: MusicSource) = logout(source)
}
