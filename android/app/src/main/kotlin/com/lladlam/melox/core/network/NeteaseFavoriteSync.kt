package com.lladlam.melox.core.network

import android.content.Context
import com.lladlam.melox.core.account.NeteaseSessionStore
import com.lladlam.melox.core.library.NeteaseLibraryClient
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The inbox establishes tap order off the UI thread; unrelated songs can run concurrently. */
object NeteaseFavoriteSync {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val locks = Array(128) { Mutex() }
    private val active = ConcurrentHashMap<Pair<String, Long>, String>()
    private val inbox = Channel<Submission>(Channel.UNLIMITED)
    private lateinit var app: Context
    private data class Submission(val item: FavoriteIntent, val debounce: Boolean, val offline: Boolean,
        val result: CompletableDeferred<Result<Unit>>)

    internal fun install(context: Context) {
        app = context.applicationContext
        scope.launch {
            for (s in inbox) {
                val key = s.item.key
                try {
                    check(currentOwner() == s.item.owner) { "登录状态已变更" }
                    active[key] = s.item.revision
                    journal().put(s.item)
                } catch (e: Exception) {
                    active.remove(key, s.item.revision)
                    s.result.complete(Result.failure(e))
                    continue
                }
                scope.launch {
                    try {
                        if (s.debounce) delay(350)
                        s.result.complete(send(s.item, s.offline, false))
                    } catch (e: CancellationException) {
                        s.result.cancel(e); throw e
                    } catch (e: Exception) {
                        s.result.complete(Result.failure(e))
                    } finally { active.remove(key, s.item.revision) }
                }
            }
        }
    }
    private fun journal() = checkNotNull(NeteaseFavoriteOutbox.journal)
    private fun currentOwner() = NeteaseFavoriteOutbox.owner(NeteaseSessionStore.readCookie(app))
    private fun enqueue(cookie: String, id: Long, liked: Boolean, debounce: Boolean, offline: Boolean): Deferred<Result<Unit>> {
        val result = CompletableDeferred<Result<Unit>>()
        val owner = NeteaseFavoriteOutbox.owner(cookie)
        if (owner == null || id <= 0 || !::app.isInitialized) {
            result.complete(Result.failure(IllegalStateException("请先登录网易云音乐并选择有效歌曲")))
        } else {
            inbox.trySend(Submission(FavoriteIntent(owner, id, liked), debounce, offline, result)).getOrThrow()
        }
        return result
    }
    fun submit(cookie: String, songId: Long, liked: Boolean, queueOffline: Boolean = true,
        onResult: (Result<Unit>) -> Unit = {}) {
        val result = enqueue(cookie, songId, liked, true, queueOffline)
        scope.launch {
            val value = result.await()
            if (value.exceptionOrNull() !is Superseded && NeteaseFavoriteOutbox.owner(cookie) == currentOwner()) onResult(value)
        }
    }
    fun submit(context: Context, songId: Long, liked: Boolean, onResult: (Result<Unit>) -> Unit = {}) =
        submit(NeteaseSessionStore.readCookie(context), songId, liked, onResult = onResult)

    suspend fun submitAndWait(app: Context, songId: Long, liked: Boolean, cookie: String): Result<Unit> {
        if (NeteaseFavoriteOutbox.owner(cookie) != NeteaseFavoriteOutbox.owner(NeteaseSessionStore.readCookie(app)))
            return Result.failure(IllegalStateException("账号已更换"))
        return enqueue(cookie, songId, liked, false, true).await()
    }
    private class Superseded : IllegalStateException("收藏操作已更新")
    internal suspend fun resume(item: FavoriteIntent) = send(item, true, true)
    private suspend fun send(item: FavoriteIntent, offline: Boolean, background: Boolean): Result<Unit> =
        locks[item.key.hashCode() and 127].withLock {
            val store = journal()
            fun current(): Boolean {
                val rev = active[item.key]
                return (if (background) rev == null else rev == item.revision) && currentOwner() == item.owner
            }
            if (!current() || item.pending || !store.contains(item)) return@withLock Result.failure(Superseded())
            val cookie = NeteaseSessionStore.readCookie(app)
            fun pinned(): String {
                if (NeteaseFavoriteOutbox.owner(cookie) != item.owner || !current()) throw Superseded()
                return cookie
            }
            val ops = NeteaseMusicOperationsClient(cookieProvider = ::pinned, context = app)
            try {
                val uid = ops.setSongLiked(item.song, item.liked) {
                    pinned()
                    store.dispatch(item)
                    pinned()
                }
                store.clear(setOf(item.copy(pending = true)))
                if (!current()) throw Superseded()
                // A failed secondary write never restarts the primary like request.
                try {
                    val pid = likedPlaylist(item.owner, uid, ::pinned)
                    if (pid != null && current()) {
                        if (item.liked) ops.addSongToPlaylist(item.song, pid) else ops.removeSongFromPlaylist(item.song, pid)
                    }
                } catch (e: CancellationException) { throw e } catch (_: Exception) { /* server reconciles asynchronously */ }
                if (!current()) throw Superseded()
                Result.success(Unit)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (!offline || e is NeteaseRequestException && e.code in setOf(301, 400, 401, 403)) store.clear(setOf(item))
                Result.failure(if (current()) e else Superseded())
            }
        }

    private val playlistLock = Mutex()
    private var cachedPlaylist: Triple<String, Long, Long>? = null
    private suspend fun likedPlaylist(owner: String, uid: Long, cookie: () -> String): Long? = playlistLock.withLock {
        cachedPlaylist?.takeIf { it.first == owner && it.second == uid }?.let { return@withLock it.third }
        val row = NeteaseLibraryClient(cookieProvider = cookie, context = app).userPlaylistsBlocking(uid)
            .singleOrNull { it.specialType == 5 && it.creatorUserId == uid && it.id > 0 } ?: return@withLock null
        cookie()
        cachedPlaylist = Triple(owner, uid, row.id)
        row.id
    }
}
