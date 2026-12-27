package com.lladlam.melox.ui.settings

import com.lladlam.melox.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.lladlam.melox.core.provider.kugou.KugouLiteCheckInStore
import com.lladlam.melox.core.provider.kugou.KugouLiteDailyCheckIn
import com.lladlam.melox.core.provider.kugou.KugouLiteProvider
import com.lladlam.melox.core.provider.kugou.KugouLiteVip
import com.lladlam.melox.core.provider.kugou.KugouSessionStore
import com.lladlam.melox.ui.glass.MeloXGlassButton
import com.lladlam.melox.ui.glass.MeloXGlassButtonStyle
import com.lladlam.melox.ui.glass.MeloXAlertDialog
import com.lladlam.melox.ui.glass.MeloXGlassToggle
import com.lladlam.melox.ui.glass.MeloXIosGroupedList
import com.lladlam.melox.ui.glass.MeloXIosListRow
import com.lladlam.melox.ui.provider.MeloXProviderServicesActivity
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Content hosted by the standard settings detail page, including its backdrop and navigation. */
@Composable
internal fun KugouLiteVipSettings() {
    val context = LocalContext.current
    val app = context.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var session by remember { mutableStateOf(KugouSessionStore.readLite(app)) }
    var today by remember { mutableStateOf(LocalDate.now().toString()) }
    var vip by remember { mutableStateOf<KugouLiteVip?>(null) }
    var checkIn by remember { mutableStateOf(KugouLiteCheckInStore.read(app)) }
    var busy by remember { mutableStateOf(false) }
    var confirmCheckIn by remember { mutableStateOf(false) }
    var message by rememberSaveable(session.userId) { mutableStateOf<String?>(null) }
    val provider = remember(app) {
        KugouLiteProvider(
            context = app,
            sessionProvider = { KugouSessionStore.readLite(app) },
            persistAuth = { KugouSessionStore.updateLiteEntitlements(app, auth = it) },
            persistDfid = { KugouSessionStore.updateLiteDfid(app, it) },
            persistVip = { value ->
                KugouSessionStore.updateLiteEntitlements(
                    context = app, vipType = value.vipType,
                    vipExpiresAtEpochSeconds = value.expiresAtEpochSeconds,
                    superVip = value.superVip, vipActive = value.isVip,
                    freeListenEligible = value.freeListen,
                )
            },
        )
    }
    val refresh: () -> Unit = {
        if (!busy) {
            busy = true
            scope.launch {
                try {
                    val current = KugouSessionStore.readLite(app)
                    if (current.userId != session.userId || current.token != session.token) {
                        vip = null
                        confirmCheckIn = false
                        message = null
                    }
                    session = current
                    today = LocalDate.now().toString()
                    if (session.isLoggedIn) {
                        // Automatic daily reward; no-op when disabled or already done today.
                        KugouLiteDailyCheckIn.run(app)
                        checkIn = KugouLiteCheckInStore.read(app)
                        checkIn.message?.let { message = it }
                        vip = provider.vipStatus(force = true)
                    } else {
                        checkIn = KugouLiteCheckInStore.read(app)
                        vip = null
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    message = error.message ?: context.getString(R.string.lite_vip_error)
                } finally {
                    busy = false
                }
            }
        }
    }
    val latestRefresh by rememberUpdatedState(refresh)
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) latestRefresh()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    MeloXIosGroupedList(surfaceColor = MaterialTheme.colorScheme.surface) {
        MeloXIosListRow(
            title = context.getString(R.string.lite_vip_account),
            subtitle = if (session.isLoggedIn) "ID: ${session.userId}" else context.getString(R.string.lite_vip_hint),
            subtitleMaxLines = 4,
            detail = if (session.isLoggedIn) context.getString(R.string.provider_logged_in) else context.getString(R.string.podcast_sign_in_action),
            onClick = if (busy) null else ({ MeloXProviderServicesActivity.launch(context) }),
            showTopSeparator = false,
        )
        MeloXIosListRow(
            title = context.getString(R.string.lite_vip_status),
            detail = when {
                !session.isLoggedIn -> context.getString(R.string.provider_not_signed_in)
                vip == null -> context.getString(R.string.lite_vip_pending)
                vip?.superVip == true -> context.getString(R.string.lite_vip_super)
                vip?.isVip == true -> "VIP"
                vip?.freeListen == true -> context.getString(R.string.lite_vip_listen)
                else -> context.getString(R.string.lite_vip_none)
            },
            showTopSeparator = true,
        )
        vip?.expiresAtEpochSeconds?.takeIf { it > 0L }?.let { expiry ->
            MeloXIosListRow(
                title = context.getString(R.string.lite_vip_expiry),
                detail = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(expiry * 1_000L)),
                showTopSeparator = true,
            )
        }
    }
    Spacer(Modifier.height(18.dp))
    Text(context.getString(R.string.lite_vip_daily), Modifier.padding(start = 8.dp, bottom = 8.dp), fontSize = 13.sp,
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = .48f))
    MeloXIosGroupedList(surfaceColor = MaterialTheme.colorScheme.surface) {
        if (session.isLoggedIn) {
            MeloXIosListRow(
                title = context.getString(R.string.lite_vip_today),
                subtitle = today,
                detail = when {
                    !session.isLoggedIn -> context.getString(R.string.provider_not_signed_in)
                    checkIn.successDay == today -> context.getString(R.string.lite_vip_done)
                    checkIn.attemptDay == today -> context.getString(R.string.lite_vip_retry)
                    else -> context.getString(R.string.lite_vip_todo)
                },
                showTopSeparator = false,
            )
            MeloXIosListRow(
                title = context.getString(R.string.lite_vip_pass),
                detail = if (checkIn.successDay == today) context.getString(R.string.lite_vip_claimed) else context.getString(R.string.lite_vip_unclaimed),
                showTopSeparator = true,
            )
            MeloXIosListRow(
                title = context.getString(R.string.lite_vip_lite),
                detail = if (checkIn.upgradedDay == today) context.getString(R.string.lite_vip_upgraded) else context.getString(R.string.lite_vip_not_upgraded),
                showTopSeparator = true,
            )
        }
        MeloXIosListRow(
            title = context.getString(R.string.lite_vip_auto),
            subtitle = context.getString(R.string.lite_vip_auto_note),
            subtitleMaxLines = 6,
            trailing = {
                MeloXGlassToggle(
                    checked = checkIn.autoEnabled,
                    onCheckedChange = { enabled ->
                        KugouLiteCheckInStore.setAutoEnabled(app, enabled)
                        checkIn = KugouLiteCheckInStore.read(app)
                        if (enabled && session.isLoggedIn) refresh()
                    },
                )
            },
            showTopSeparator = session.isLoggedIn,
        )
        if (session.isLoggedIn) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    context.getString(R.string.lite_vip_rules),
                    fontSize = 13.sp, lineHeight = 19.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f),
                )
                MeloXGlassButton(
                    onClick = { confirmCheckIn = true },
                    enabled = session.isLoggedIn && !busy,
                    modifier = Modifier.fillMaxWidth(),
                    style = MeloXGlassButtonStyle.BorderedProminent,
                ) { Text(if (busy) context.getString(R.string.settings_ui_busy) else context.getString(R.string.lite_vip_claim)) }
                MeloXGlassButton(onClick = refresh, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                    style = MeloXGlassButtonStyle.Plain) { Text(context.getString(R.string.action_refresh)) }
                message?.let { Text(it, fontSize = 13.sp, lineHeight = 19.sp, color = MaterialTheme.colorScheme.onSurface) }
            }
        }
    }
    Text(
        context.getString(R.string.lite_vip_note),
        Modifier.padding(horizontal = 6.dp, vertical = 10.dp), fontSize = 12.sp, lineHeight = 18.sp,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .5f),
    )

    MeloXAlertDialog(visible = confirmCheckIn && session.isLoggedIn, onDismiss = { confirmCheckIn = false }, title = context.getString(R.string.settings_route_vip)) {
        Text(
            context.getString(R.string.lite_vip_confirm),
            Modifier.padding(top = 10.dp),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = .62f),
        )
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MeloXGlassButton(onClick = { confirmCheckIn = false }, modifier = Modifier.weight(1f),
                style = MeloXGlassButtonStyle.Plain) { Text(context.getString(R.string.action_cancel)) }
            MeloXGlassButton(
                enabled = !busy,
                onClick = {
                    confirmCheckIn = false
                    if (!busy) {
                        busy = true
                        scope.launch {
                            try {
                                val result = KugouLiteDailyCheckIn.run(
                                    app, force = true, requireAutoEnabled = false,
                                )
                                checkIn = KugouLiteCheckInStore.read(app)
                                message = result?.message ?: checkIn.message
                                vip = provider.vipStatus(force = true)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                message = error.message ?: context.getString(R.string.lite_vip_error)
                            } finally {
                                busy = false
                            }
                        }
                    }
                },
                modifier = Modifier.weight(1f), style = MeloXGlassButtonStyle.BorderedProminent,
            ) { Text(context.getString(R.string.lite_vip_claim)) }
        }
    }
}
