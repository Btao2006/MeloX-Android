package com.lladlam.melox.ui.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.lladlam.melox.MeloXAppVisibility
import com.lladlam.melox.ui.settings.MeloXSettingsRuntime
import java.io.IOException
import kotlinx.coroutines.delay

/** The opt-out only changes metering, never transport or internet validation. */
internal enum class MvAccess { Checking, Offline, Metered, NotValidated, MonitorFailed, Allowed }

internal data class MvCapabilities(
    val internet: Boolean,
    val validated: Boolean,
    val unmetered: Boolean,
) {
    /** Metering is the only user-selectable restriction; transport never blocks playback. */
    fun access(unmeteredOnly: Boolean): MvAccess = when {
        !internet || !validated -> MvAccess.NotValidated
        unmeteredOnly && !unmetered -> MvAccess.Metered
        else -> MvAccess.Allowed
    }
}

private fun NetworkCapabilities.mvCapabilities() = MvCapabilities(
    internet = hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
    validated = hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
    unmetered = hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
)

internal data class MvNetworkState(
    val handle: Long? = null,
    val caps: MvCapabilities? = null,
    val pending: MvAccess = MvAccess.Checking,
) {
    fun available(id: Long) = if (id == handle) this else MvNetworkState(handle = id)
    fun changed(id: Long, value: MvCapabilities) = if (id == handle) copy(caps = value) else this
    fun lost(id: Long) = if (id == handle) MvNetworkState(pending = MvAccess.Offline) else this
    fun access(unmeteredOnly: Boolean) = caps?.access(unmeteredOnly) ?: pending
}

/** Composed only while the cover host is resumed. All state transitions run on main. */
@Composable
internal fun rememberMvAccess(retry: Int): MvAccess {
    val app = LocalContext.current.applicationContext
    val cm = remember(app) { app.getSystemService(ConnectivityManager::class.java) } ?: return MvAccess.MonitorFailed
    val unmeteredOnly = MeloXSettingsRuntime.bilibiliMvUnmeteredOnly
    var state by remember(cm, retry) { mutableStateOf(MvNetworkState()) }
    DisposableEffect(cm, retry) {
        val main = Handler(Looper.getMainLooper())
        var active = true
        val watch = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                main.post { if (active) state = state.available(network.networkHandle) }
            }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                val observed = caps.mvCapabilities()
                main.post { if (active) state = state.changed(network.networkHandle, observed) }
            }
            override fun onLost(network: Network) {
                main.post { if (active) state = state.lost(network.networkHandle) }
            }
        }
        val registered = runCatching { cm.registerDefaultNetworkCallback(watch) }.isSuccess
        if (!registered) state = MvNetworkState(pending = MvAccess.MonitorFailed)
        onDispose {
            active = false
            if (registered) runCatching { cm.unregisterNetworkCallback(watch) }
        }
    }
    val access = state.access(unmeteredOnly)
    val expected = state
    LaunchedEffect(cm, retry, expected, access) {
        // No callback when offline, and API 24/25 may omit the initial capabilities event.
        // Never synchronously re-query ConnectivityManager inside a network callback.
        if (access == MvAccess.Checking) {
            delay(600L)
            if (state != expected) return@LaunchedEffect
            state = runCatching {
                val current = cm.activeNetwork
                if (current == null) MvNetworkState(pending = MvAccess.Offline)
                else MvNetworkState(current.networkHandle, cm.getNetworkCapabilities(current)?.mvCapabilities(), MvAccess.MonitorFailed)
            }.getOrElse { MvNetworkState(pending = MvAccess.MonitorFailed) }
        }
    }
    LaunchedEffect(access, state.caps, unmeteredOnly) {
        if (access != MvAccess.Checking) {
            android.util.Log.i("MeloXMv", "access=$access unmeteredOnly=$unmeteredOnly caps=${state.caps}")
        }
    }
    return access
}

/** Recheck when opening a network resource, not on cache hits or playback ticks. */
internal fun requireMvNetwork(app: Context) {
    val allowed = MeloXAppVisibility.isForeground && MeloXSettingsRuntime.bilibiliMvEnabled && runCatching {
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return@runCatching false
        cm.getNetworkCapabilities(cm.activeNetwork)?.mvCapabilities()
            ?.access(MeloXSettingsRuntime.bilibiliMvUnmeteredOnly) == MvAccess.Allowed
    }.getOrDefault(false)
    if (!allowed) throw IOException("MV network not available")
}
