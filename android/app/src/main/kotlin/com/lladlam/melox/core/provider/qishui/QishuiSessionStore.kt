package com.lladlam.melox.core.provider.qishui

import android.content.Context
import com.lladlam.melox.core.account.SecureSessionPreferences
import java.security.SecureRandom

data class QishuiSession(
    val sessionId: String = "",
    /** Full passport cookie header (sessionid + sid_tt/uid_tt/...), when available. */
    val cookie: String = "",
    val userId: String = "",
    val nickname: String = "",
    /** 账号头像：登录时服务端下发的完整签名 URL（可直接加载）。 */
    val avatarUrl: String = "",
    val deviceId: String = "",
    val installId: String = "",
    /**
     * 车机 OAuth 通道的凭证（见 QishuiCarAuth）。和 sessionid 是两条独立通道：
     * passport 扫码在平台侧已废，新登录只写这几个字段。
     */
    val ticket: String = "",
    val guardKey: String = "",
    val guardCert: String = "",
    val guardTsSign: String = "",
    val accessCode: String = "",
    val ticketExpiresAt: Long = 0L,
    /** 车机开放平台要求的 19 位设备号（与 PC 通道的 device_id 不同）。 */
    val carDeviceId: String = "",
) {
    val isLoggedIn: Boolean get() = sessionId.isNotBlank() || cookie.isNotBlank() || ticket.isNotBlank()
}

/** Qishui credentials never share another provider's cookie jar or preferences. */
object QishuiSessionStore {
    private var carGeneration = 0L
    @Synchronized internal fun carRevision(): Long = carGeneration
    // Reuse the app-wide recovery path: some OEM keystores (notably older
    // EMUI builds) can reject an otherwise valid master key after an update.
    // A direct EncryptedSharedPreferences.create() then threw during startup
    // instead of degrading to a signed-out provider.
    private fun preferences(context: Context) = SecureSessionPreferences.openEncrypted(
        context.applicationContext,
        "melox_qishui_session",
    )

    @Synchronized
    fun read(context: Context): QishuiSession {
        val prefs = preferences(context)
        fun identity(key: String): String = prefs.getString(key, null)?.takeIf(String::isNotBlank) ?: run {
            val random = SecureRandom()
            buildString { repeat(16) { append(random.nextInt(10)) } }.also { prefs.edit().putString(key, it).apply() }
        }
        val ticket = prefs.getString("ticket", "").orEmpty()
        val usePc = ticket.isBlank() && !prefs.getBoolean("pc_identity_unknown", false)
        return QishuiSession(
            sessionId = if (usePc) prefs.getString("sessionid", "").orEmpty() else "",
            cookie = if (usePc) prefs.getString("cookie", "").orEmpty() else "",
            userId = prefs.getString(if (ticket.isBlank() && prefs.contains("pc_user_id")) "pc_user_id" else "user_id", "").orEmpty(),
            nickname = prefs.getString(if (ticket.isBlank() && prefs.contains("pc_nickname")) "pc_nickname" else "nickname", "").orEmpty(),
            avatarUrl = prefs.getString(if (ticket.isBlank() && prefs.contains("pc_avatar_url")) "pc_avatar_url" else "avatar_url", "").orEmpty(),
            deviceId = identity("device_id"),
            installId = identity("install_id"),
            ticket = ticket,
            guardKey = prefs.getString("guard_key", "").orEmpty(),
            guardCert = prefs.getString("guard_cert", "").orEmpty(),
            guardTsSign = prefs.getString("guard_ts_sign", "").orEmpty(),
            accessCode = prefs.getString("access_code", "").orEmpty(),
            ticketExpiresAt = prefs.getLong("ticket_expires_at", 0L),
            carDeviceId = prefs.getString("car_device_id", "").orEmpty(),
        )
    }

    @Synchronized
    fun save(context: Context, sessionId: String, cookie: String, userId: String, nickname: String) {
        require(sessionId.isNotBlank() && sessionId.none { it.isWhitespace() || it == ';' })
        val safeCookie = cookie.takeIf { it.isNotBlank() && cookie.none { ch -> ch == '\n' || ch == '\r' } }.orEmpty()
        val prefs = preferences(context)
        prefs.edit().putString("sessionid", sessionId).putString("cookie", safeCookie)
            .putString("pc_user_id", userId).putString("pc_nickname", nickname).putString("pc_avatar_url", "").remove("pc_identity_unknown")
            .apply()
    }

    /**
     * 车机通道的设备号：协议要求 19 位纯数字，和 `device_id`（16 位）不是一回事，
     * 单独持久化，避免每次登录换设备号被服务端当成新设备。
     */
    @Synchronized
    fun carDeviceId(context: Context): String {
        val prefs = preferences(context)
        val existing = prefs.getString("car_device_id", "").orEmpty()
        if (existing.matches(Regex("^\\d{19}$"))) return existing
        val random = SecureRandom()
        val fresh = buildString { repeat(19) { append(random.nextInt(10)) } }.takeIf { it.first() != '0' }
            ?: ("1" + buildString { repeat(18) { append(random.nextInt(10)) } })
        prefs.edit().putString("car_device_id", fresh).apply()
        return fresh
    }

    /** 保存车机 OAuth 凭证（登录成功后调用）。 */
    @Synchronized
    fun saveTicket(
        context: Context,
        ticket: String,
        guardKey: String,
        guardCert: String,
        guardTsSign: String,
        accessCode: String,
        expiresAt: Long,
        userId: String,
        nickname: String,
        avatarUrl: String = "",
        expected: QishuiSession? = null,
    ) {
        require(ticket.isNotBlank() && userId.isNotBlank())
        if (expected != null) check(read(context) == expected) { "汽水账号已切换" }
        val prefs = preferences(context)
        val previous = read(context)
        prefs.edit().apply {
            if (previous.ticket.isBlank() && previous.sessionId.isNotBlank() && !prefs.contains("pc_user_id")) {
                putString("pc_user_id", previous.userId)
                putString("pc_nickname", previous.nickname)
                putString("pc_avatar_url", previous.avatarUrl)
            }
        }
            .putString("ticket", ticket)
            .putString("guard_key", guardKey)
            .putString("guard_cert", guardCert)
            .putString("guard_ts_sign", guardTsSign)
            .putString("access_code", accessCode)
            .putLong("ticket_expires_at", expiresAt)
            .putString("user_id", userId)
            .putString("nickname", nickname)
            .putString("avatar_url", avatarUrl)
            .apply()
        carGeneration++
    }

    /** 在线 profile 补到的头像写回 session，供离线/失败路径读取。 */
    @Synchronized
    fun saveAvatar(context: Context, avatarUrl: String, expected: QishuiSession? = null) {
        if (expected != null && read(context) != expected) return
        preferences(context).edit().putString(if (read(context).ticket.isBlank()) "pc_avatar_url" else "avatar_url", avatarUrl).apply()
    }

    /** A legacy mixed record may have lost its PC identity. In that case retain its values on disk but require a new login. */
    @Synchronized
    internal fun clearCar(context: Context, expected: QishuiSession) {
        check(read(context) == expected && expected.ticket.isNotBlank()) { "汽水车机账号已切换" }
        val prefs = preferences(context)
        prefs.edit().apply {
            if (!prefs.getString("ticket", "").isNullOrBlank() && !prefs.contains("pc_user_id")) {
                putString("pc_user_id", ""); putString("pc_nickname", ""); putString("pc_avatar_url", "")
                putBoolean("pc_identity_unknown", true)
            }
        }.remove("ticket").remove("guard_key").remove("guard_cert").remove("guard_ts_sign")
            .remove("access_code").remove("ticket_expires_at").apply()
        carGeneration++
    }

    @Synchronized
    fun clear(context: Context) {
        preferences(context).edit().remove("sessionid").remove("cookie").remove("user_id").remove("nickname")
            .remove("avatar_url").remove("ticket").remove("guard_key").remove("guard_cert").remove("guard_ts_sign")
            .remove("access_code").remove("ticket_expires_at")
            .remove("pc_user_id").remove("pc_nickname").remove("pc_avatar_url").remove("pc_identity_unknown").apply()
        carGeneration++
    }
}
