package com.lladlam.melox.core.provider.youtubemusic

import android.content.Context
import com.metrolist.innertube.YouTube
import com.metrolist.innertube.models.YouTubeChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Square-compatible YouTube Music session: cookie plus visitor/data-sync context. */
data class YouTubeSession(
    val cookie: String = "",
    val visitorData: String = "",
    val dataSyncId: String = "",
    val pageId: String = "",
    val accountName: String = "",
    val authUser: String = "0",
) {
    /** Square treats a stored cookie as signed in. `dataSyncId` only picks a channel. */
    val isLoggedIn: Boolean get() = hasYouTubeAuthCookie(cookie)
}

object YouTubeSessionStore {
    private val revisionState = MutableStateFlow(0L)
    val revision = revisionState.asStateFlow()
    private val expiredState = MutableStateFlow(false)
    val expired = expiredState.asStateFlow()
    private val accountMutex = Mutex()
    private const val PreferencesName = "melox_youtube_music_session"
    private const val Cookie = "cookie"
    private const val VisitorData = "visitor_data"
    private const val DataSyncId = "data_sync_id"
    private const val PageId = "page_id"
    private const val AccountName = "account_name"
    private const val AuthUser = "auth_user"

    @Volatile private var appliedFingerprint: String? = null

    @Synchronized
    fun read(context: Context): YouTubeSession = preferences(context).let {
        YouTubeSession(
            cookie = it.getString(Cookie, "").orEmpty(),
            visitorData = it.getString(VisitorData, "").orEmpty(),
            dataSyncId = it.getString(DataSyncId, "").orEmpty(),
            pageId = it.getString(PageId, "").orEmpty(),
            accountName = it.getString(AccountName, "").orEmpty(),
            authUser = it.getString(AuthUser, "0").orEmpty(),
        )
    }

    internal data class CatalogPin(val session: YouTubeSession, val revision: Long, val expired: Boolean)

    @Synchronized internal fun catalogPin(context: Context): CatalogPin = CatalogPin(read(context), revision.value, expiredState.value)
    @Synchronized internal fun current(context: Context, pin: CatalogPin): Boolean =
        revision.value == pin.revision && expiredState.value == pin.expired && read(context) == pin.session

    internal suspend fun <T> catalog(context: Context, pin: CatalogPin, guard: () -> Boolean,
        read: suspend (YouTube.ChannelCatalog) -> T): T {
        check(guard() && current(context, pin)) { "YouTube Music 频道已切换，请刷新" }
        val s = pin.session
        return YouTube.withChannelCatalog(s.cookie, s.visitorData, s.dataSyncId, s.pageId, s.authUser,
            com.metrolist.innertube.models.YouTubeLocale.fromLocale(context.resources.configuration.locales[0]), read)
            .also { check(guard() && current(context, pin)) { "YouTube Music 频道已切换，请刷新" } }
    }

    private var writing: YouTubeSession? = null

    /** Channel validation and mutations share one lock. Never hold the JVM monitor across suspension. */
    internal suspend fun <T> mutate(context: Context, expected: YouTubeSession, action: suspend () -> T): T =
        accountMutex.withLock {
            val generation = revision.value
            synchronized(this) {
                check(expected.isLoggedIn && read(context) == expected && writing == null) { "YouTube Music 账号或频道已切换" }
                applyToInnerTube(expected)
                writing = expected
            }
            try {
                action().also { check(read(context) == expected && revision.value == generation) { "账号或频道已切换，请刷新" } }
            } finally {
                synchronized(this) {
                    writing = null
                    apply(context, force = true)
                }
            }
        }

    @Synchronized
    fun apply(context: Context, force: Boolean = false): YouTubeSession = read(context).also {
        // Language changes do not change the auth fingerprint. Refresh this
        // independently so a regionless app language never sends an empty gl.
        YouTube.locale = com.metrolist.innertube.models.YouTubeLocale.fromLocale(
            context.resources.configuration.locales[0],
        )
        if (force) appliedFingerprint = null
        applyToInnerTube(it)
    }

    @Synchronized
    fun write(context: Context, session: YouTubeSession) {
        preferences(context).edit()
            .putString(Cookie, session.cookie)
            .putString(VisitorData, session.visitorData)
            .putString(DataSyncId, session.dataSyncId)
            .putString(PageId, session.pageId)
            .putString(AccountName, session.accountName)
            .putString(AuthUser, session.authUser)
            .apply()
        if (writing == null) applyToInnerTube(session)
        expiredState.value = false
        revisionState.value += 1
    }

    @Synchronized
    fun clear(context: Context) {
        val savedCookie = read(context).cookie
        preferences(context).edit().clear().apply()
        if (writing == null) {
            YouTube.cookie = null
            YouTube.visitorData = null
            YouTube.dataSyncId = null
            YouTube.pageId = null
            YouTube.authUser = "0"
            appliedFingerprint = null
        }
        expiredState.value = false
        revisionState.value += 1
        runCatching {
            val manager = android.webkit.CookieManager.getInstance()
            val names = savedCookie.split(';')
                .mapNotNull { it.trim().substringBefore('=', "").ifBlank { null } }
            for (domain in listOf("https://music.youtube.com", "https://www.youtube.com", "https://accounts.google.com")) {
                for (name in names) {
                    manager.setCookie(domain, "$name=; Max-Age=0; Path=/; SameSite=Lax")
                    manager.setCookie(domain, "$name=; Max-Age=0; Path=/; Domain=.youtube.com; SameSite=Lax")
                }
            }
            manager.flush()
        }
    }

    @Synchronized
    internal fun clearIfCurrent(context: Context, pin: CatalogPin) {
        check(pin.session.isLoggedIn && current(context, pin) && writing == null) { "CANCELLED" }
        clear(context)
    }

    fun authFingerprint(context: Context): String {
        val session = read(context)
        val raw = listOf(session.cookie, session.visitorData, session.dataSyncId, session.pageId, session.authUser).joinToString("|")
        return MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    internal suspend fun verifyCandidate(context: Context, candidate: YouTubeSession): YouTubeSession = withContext(Dispatchers.IO) {
        require(candidate.isLoggedIn)
        val (info, visitor) = YouTube.probeAccount(candidate.cookie, candidate.visitorData, candidate.dataSyncId,
            candidate.pageId, candidate.authUser,
            com.metrolist.innertube.models.YouTubeLocale.fromLocale(context.resources.configuration.locales[0]))
        candidate.copy(accountName = info.name, visitorData = visitor)
    }

    @Synchronized
    internal fun replaceVerified(context: Context, expected: YouTubeSession, revisionAtStart: Long, candidate: YouTubeSession) {
        check(read(context) == expected && revision.value == revisionAtStart) { "YouTube Music 账号已切换" }
        write(context, candidate)
    }

    /** Validation uses the selected channel's isolated client, never the player's mutable transport. */
    suspend fun revalidate(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        accountMutex.withLock {
            val pin = catalogPin(context)
            if (!pin.session.isLoggedIn) return@withLock Result.success(Unit)
            val verified = runCatching { verifyCandidate(context, pin.session) }
            val failure = verified.exceptionOrNull()
            if (failure is CancellationException) throw failure
            synchronized(this@YouTubeSessionStore) {
                if (!current(context, pin)) return@withLock Result.failure<Unit>(IllegalStateException("CANCELLED"))
                verified.onSuccess { candidate ->
                    if (candidate != pin.session) write(context, candidate) else expiredState.value = false
                }.onFailure {
                    // A transient network error neither expires a usable session nor revives an expired one.
                    if (isExplicitAuthFailure(it)) expiredState.value = true
                }
            }
            verified.map { Unit }
        }
    }

    internal fun isExplicitAuthFailure(failure: Throwable): Boolean =
        generateSequence(failure) { cause -> cause.cause?.takeUnless { it === cause } }.take(8).any { cause ->
            cause is io.ktor.client.plugins.ResponseException && cause.response.status.value in setOf(401, 403)
        }

    suspend fun channels(context: Context): List<YouTubeChannel> = withContext(Dispatchers.IO) {
        val pin = catalogPin(context)
        if (!pin.session.isLoggedIn) return@withContext emptyList()
        check(!pin.expired) { "AUTH_EXPIRED" }
        catalog(context, pin, { true }) { channel -> channel.accounts().getOrThrow() }
    }

    /** Validate the page/data-sync pair before persisting it, as Square does. */
    suspend fun useChannel(context: Context, channel: YouTubeChannel,
        expectedRevision: Long = revision.value, commit: (() -> Unit) -> Unit = { it() }) = withContext(Dispatchers.IO) {
        accountMutex.withLock {
            val saved = read(context)
            val generation = revision.value
            check(saved.isLoggedIn && generation == expectedRevision) { "YouTube Music 账号已切换" }
            val candidate = saved.copy(pageId = channel.pageId.orEmpty(), dataSyncId = channel.dataSyncId.orEmpty(), accountName = channel.name)
            val verified = verifyCandidate(context, candidate)
            commit { replaceVerified(context, saved, generation, verified) }
        }
    }

    @Synchronized
    private fun applyToInnerTube(session: YouTubeSession) {
        check(writing == null || writing == session) { "YouTube Music 账号切换中" }
        val fingerprint = listOf(session.cookie, session.visitorData, session.dataSyncId, session.pageId, session.authUser).joinToString("|")
        if (fingerprint == appliedFingerprint) return
        YouTube.cookie = session.cookie.takeIf(String::isNotBlank)
        YouTube.visitorData = session.visitorData.takeIf(String::isNotBlank)
        YouTube.dataSyncId = session.dataSyncId.takeIf(String::isNotBlank)
        YouTube.pageId = session.pageId.takeIf(String::isNotBlank)
        YouTube.authUser = session.authUser
        appliedFingerprint = fingerprint
    }

    private fun preferences(context: Context) =
        com.lladlam.melox.core.account.SecureSessionPreferences.openEncrypted(context, PreferencesName)
}
