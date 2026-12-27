package com.lladlam.melox.core.plugin

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.lladlam.melox.core.music.model.SourceId
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

/** Independent aliases and authenticated ciphertext per plugin/account; never resets shared keys. */
class PluginAccountVault(context: Context, private val source: SourceId) {
    init { require(source.value.startsWith("plugin:")) { "plugin account namespace required" } }
    data class Account(val id: String, val displayName: String, val accountId: String? = null)
    internal class Lease(
        val source: SourceId,
        val account: Account,
        val token: String,
        val policy: PluginAuthentication? = null,
        val refreshToken: String? = null,
        val expiresAt: Long? = null,
        val selectionStamp: String? = null,
        val fields: Map<String, String> = emptyMap(),
        val linkedFingerprint: String? = null,
        val linkedArchive: String? = null,
        val current: () -> Boolean = { true },
    )
    private val app = context.applicationContext
    private val namespace = digest(source.value)
    private val root = File(context.applicationContext.noBackupFilesDir, "melox-plugin-accounts-v1/$namespace")
    private val selectedFile get() = AtomicFile(File(root, "selected"))
    private fun alias(id: String) = "melox.plugin.account.v1.$namespace.$id"
    private fun file(id: String): AtomicFile {
        require(id.matches(Regex("[a-f0-9-]{36}"))) { "invalid account id" }
        return AtomicFile(File(root, "$id.enc"))
    }
    private fun keys() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun importToken(displayName: String, token: String, policy: PluginAuthentication): Account = synchronized(lock) {
        require(policy.type == "apiToken" && policy.domains.isNotEmpty())
        create(displayName, token, policy, null, null)
    }
    fun importTokenAndActivate(displayName: String, token: String, policy: PluginAuthentication, accountId: String? = null): Account = synchronized(lock) {
        activateNew {
            require(policy.type == "apiToken" && policy.domains.isNotEmpty())
            create(displayName, token, policy, null, null, accountId = accountId)
        }
    }

    internal fun linkLegacy(archive: String, policy: PluginAuthentication, expectedFingerprint: String? = null): Account = synchronized(lock) {
        val legacy = LegacyAccountLink.linkTarget(source, archive, policy) ?: error("PERMISSION_DENIED")
        val grant = LegacyAccountLink.grant(app, source, archive, policy) ?: error("LOGIN_REQUIRED")
        check(expectedFingerprint == null || expectedFingerprint == grant.fingerprint) { "AUTH_EXPIRED" }
        val existing = accounts().firstOrNull {
            val stored = runCatching { decrypt(it.id) }.getOrNull() ?: return@firstOrNull false
            stored.linkedFingerprint == grant.fingerprint && stored.linkedArchive == archive && stored.policy == policy
        }
        if (existing != null) {
            activate(existing.id)
            return@synchronized existing
        }
        activateNew {
            create("${legacy.displayName} · 已关联", "", policy, null, null, accountId = grant.accountId, linkedFingerprint = grant.fingerprint, linkedArchive = archive)
        }
    }

    fun importSession(displayName: String, fields: Map<String, String>, policy: PluginAuthentication, accountId: String? = null): Account = synchronized(lock) {
        require(policy.type == "session" && policy.domains.isNotEmpty() && policy.fields.isNotEmpty())
        val allowed = policy.fields.toSet()
        require(fields.keys.all { it in allowed } && fields.values.any { it.isNotEmpty() }) { "invalid session fields" }
        val sanitized = policy.fields.associateWith { key ->
            val value = fields[key].orEmpty()
            require(value.length <= 4096 && value.all { it.code in 32..126 } && value.none { it in ";\r\n" }) { "invalid session field value" }
            value
        }
        require(LegacyAccountLink.validFields(source, sanitized)) { "invalid session account ID or fields" }
        create(displayName, token = "session", policy = policy, refreshToken = null, expiresAt = null, fields = sanitized, accountId = accountId)
    }

    fun importSessionAndActivate(displayName: String, fields: Map<String, String>, policy: PluginAuthentication, accountId: String? = null): Account = synchronized(lock) {
        activateNew { importSession(displayName, fields, policy, accountId) }
    }

    internal fun importOAuth(displayName: String, tokens: PluginOAuth.Tokens, policy: PluginAuthentication): Account = synchronized(lock) {
        require(policy.type == "oauth2Pkce" && policy.oauth != null)
        create(displayName, tokens.accessToken, policy, tokens.refreshToken, tokens.expiresAt)
    }
    internal fun importOAuthAndActivate(displayName: String, tokens: PluginOAuth.Tokens, policy: PluginAuthentication): Account = synchronized(lock) {
        activateNew { importOAuth(displayName, tokens, policy) }
    }

    private fun activateNew(create: () -> Account): Account {
        val account = create()
        try { activate(account.id) }
        catch (failure: Throwable) {
            // A failed AtomicFile selection write preserves its prior value. Remove only the
            // just-created credential slot, leaving all previously saved accounts untouched.
            runCatching { remove(account.id) }.exceptionOrNull()?.let(failure::addSuppressed)
            throw failure
        }
        return account
    }

    private fun create(
        displayName: String,
        token: String,
        policy: PluginAuthentication,
        refreshToken: String?,
        expiresAt: Long?,
        fields: Map<String, String> = emptyMap(),
        accountId: String? = null,
        linkedFingerprint: String? = null,
        linkedArchive: String? = null,
    ): Account {
        require(displayName.isNotBlank() && displayName.length <= 120)
        if (linkedFingerprint != null) {
            require(linkedArchive != null && LegacyAccountLink.linkTarget(source, linkedArchive, policy) != null)
            require(token.isEmpty() && policy.type in setOf("apiToken", "session") && linkedFingerprint.length == 64)
        } else if (policy.type != "session") {
            require(token.isNotEmpty() && token.length <= 4096 && token.all { it.code in 33..126 }) { "invalid API token" }
            if (policy.header.equals("Cookie", ignoreCase = true)) {
                require(token.none { it in ";,\\\"" }) { "invalid cookie token" }
            }
        }
        val cleanAccountId = accountId?.trim()?.takeIf { it.isNotEmpty() }?.also {
            require(it.length <= 128 && it.none { c -> c == '\r' || c == '\n' }) { "invalid external account id" }
        }
        require(accounts().size < 16) { "account quota exceeded" }
        check(root.isDirectory || root.mkdirs())
        val account = Account(UUID.randomUUID().toString(), displayName, cleanAccountId)
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias(account.id), KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).setRandomizedEncryptionRequired(true).build())
        val key = generator.generateKey()
        return try {
            encrypt(Lease(source, account, token, policy, refreshToken, expiresAt, fields = fields, linkedFingerprint = linkedFingerprint, linkedArchive = linkedArchive), key)
            account
        } catch (error: Throwable) {
            runCatching { file(account.id).delete(); keys().deleteEntry(alias(account.id)) }.exceptionOrNull()?.let(error::addSuppressed)
            throw error
        }
    }

    private fun encrypt(lease: Lease, key: SecretKey) {
        require(lease.source == source) { "credential source mismatch" }
        val policy = requireNotNull(lease.policy)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD("${source.value}:${lease.account.id}".toByteArray(Charsets.UTF_8))
        val auth = JSONObject().put("type", policy.type).put("header", policy.header).put("prefix", policy.prefix)
            .put("domains", org.json.JSONArray(policy.domains.toList()))
        if (policy.loginDomains.isNotEmpty()) auth.put("loginDomains", org.json.JSONArray(policy.loginDomains.toList()))
        if (policy.fields.isNotEmpty()) auth.put("fields", org.json.JSONArray(policy.fields))
        if (policy.cookieHeader != null) auth.put("cookieHeader", policy.cookieHeader)
        if (policy.cookieImport) auth.put("cookieImport", true)
        policy.oauth?.let { auth.put("oauth", JSONObject().put("authorizationEndpoint", it.authorizationEndpoint)
            .put("tokenEndpoint", it.tokenEndpoint).put("clientId", it.clientId).put("scopes", org.json.JSONArray(it.scopes))) }
        val plaintextObj = JSONObject().put("id", lease.account.id).put("displayName", lease.account.displayName).put("token", lease.token)
            .put("policy", auth).put("refreshToken", lease.refreshToken).put("expiresAt", lease.expiresAt)
        lease.linkedFingerprint?.let { plaintextObj.put("legacyLink", it) }
        lease.linkedArchive?.let { plaintextObj.put("legacyArchive", it) }
        lease.account.accountId?.let { plaintextObj.put("accountId", it) }
        if (lease.fields.isNotEmpty()) plaintextObj.put("fields", JSONObject(lease.fields))
        val plaintext = plaintextObj.toString().toByteArray(Charsets.UTF_8)
        require(plaintext.size <= 15 * 1024) { "credential record too large" }
        val ciphertext = cipher.doFinal(plaintext)
        write(file(lease.account.id), byteArrayOf(1, cipher.iv.size.toByte()) + cipher.iv + ciphertext)
    }

    /** Compare-and-swap prevents a late refresh from resurrecting a deleted/logged-out account. */
    internal fun replaceTokens(previous: Lease, tokens: PluginOAuth.Tokens): Lease = synchronized(lock) {
        replaceAuthorization(previous, tokens, requireNotNull(previous.policy), retainRefreshToken = true)
    }

    /** Explicit browser reauthorization replaces this local slot, not its identity/storage. */
    internal fun reauthorize(previous: Lease, tokens: PluginOAuth.Tokens, policy: PluginAuthentication): Lease = synchronized(lock) {
        require(policy.type == "oauth2Pkce" && policy.oauth != null)
        replaceAuthorization(previous, tokens, policy, retainRefreshToken = false)
    }

    private fun replaceAuthorization(previous: Lease, tokens: PluginOAuth.Tokens, policy: PluginAuthentication, retainRefreshToken: Boolean): Lease {
        require(previous.source == source) { "credential source mismatch" }
        check(selected() == previous.account.id) { "account changed" }
        check(previous.selectionStamp != null && sessionStamp() == previous.selectionStamp) { "account session changed" }
        val current = decrypt(previous.account.id)
        check(current.token == previous.token && current.policy == previous.policy) { "account changed" }
        val updated = Lease(source, current.account, tokens.accessToken, policy,
            tokens.refreshToken ?: current.refreshToken.takeIf { retainRefreshToken }, tokens.expiresAt)
        val key = keys().getKey(alias(current.account.id), null) as? SecretKey ?: error("account key unavailable")
        encrypt(updated, key)
        return Lease(source, updated.account, updated.token, updated.policy, updated.refreshToken, updated.expiresAt, sessionStamp())
    }

    fun accounts(): List<Account> = synchronized(lock) {
        root.listFiles().orEmpty().map { it.name.removeSuffix(".bak") }.distinct()
            .filter { it.matches(Regex("[a-f0-9-]{36}\\.enc")) }.map {
                val id = it.removeSuffix(".enc")
                runCatching { decrypt(id).account }.getOrElse { Account(id, "无法解密的账号 ${id.take(8)}（原数据已保留）") }
            }
    }
    fun selected(): String? = synchronized(lock) {
        selection()?.substringBefore('\n')?.takeIf { it.isNotEmpty() }
    }
    private fun selection(): String? = try { read(selectedFile, 128).toString(Charsets.UTF_8) }
        catch (_: FileNotFoundException) { null }
    internal fun sessionStamp(): String? = synchronized(lock) {
        val selection = selection() ?: return@synchronized null
        val id = selection.substringBefore('\n').takeIf(String::isNotEmpty) ?: return@synchronized selection
        val fingerprint = try { PluginPackageTrust.sha256(read(file(id), 16 * 1024)) }
            catch (_: FileNotFoundException) { "missing" }
        "$selection\ncredential:$fingerprint"
    }
    fun activate(id: String?) = synchronized(lock) {
        if (id != null) decrypt(id)
        check(root.isDirectory || root.mkdirs())
        write(selectedFile, (id.orEmpty() + "\n" + UUID.randomUUID().toString()).toByteArray(Charsets.UTF_8))
    }
    fun remove(id: String) = synchronized(lock) {
        if (selected() == id) activate(null)
        file(id).delete()
        keys().deleteEntry(alias(id))
    }
    fun clear() = synchronized(lock) {
        activate(null)
        val store = keys()
        store.aliases().toList().filter { it.startsWith("melox.plugin.account.v1.$namespace.") }.forEach(store::deleteEntry)
        check(!root.exists() || root.deleteRecursively()) { "cannot remove plugin credentials" }
    }
    /** The refresh credential never leaves the host OAuth client. Match a reviewed link before doing I/O. */
    internal suspend fun prepareLinkedAccount(archive: String, auth: PluginAuthentication?, guard: () -> Boolean) {
        if (auth == null || LegacyAccountLink.linkTarget(source, archive, auth) != com.lladlam.melox.core.music.model.MusicSource.Spotify) return
        val stamp = sessionStamp() ?: return
        val fingerprint = synchronized(lock) {
            val entry = decrypt(selected() ?: return)
            if (entry.policy != auth || entry.linkedArchive != archive) return
            entry.linkedFingerprint ?: return
        }
        val login = com.lladlam.melox.core.provider.spotify.SpotifySessionStore.read(app)
        if (!login.isLoggedIn || !login.needsRefresh() || login.accountId.isBlank() || login.refreshToken.isBlank() ||
            PluginPackageTrust.sha256(login.accountId.toByteArray()) != fingerprint) return
        check(sessionStamp() == stamp && guard()) { "CANCELLED" }
        com.lladlam.melox.core.provider.spotify.SpotifyApiClient(app,
            com.lladlam.melox.core.provider.spotify.SpotifyClientConfig.effective(app),
            com.lladlam.melox.core.network.MeloXHttpClient.shared).ensureFresh(login)
        check(sessionStamp() == stamp && guard()) { "CANCELLED" }
    }

    internal fun lease(archive: String? = null): Lease? = synchronized(lock) {
        val stamp = sessionStamp()
        val stored = decrypt(selected() ?: return@synchronized null)
        val fingerprint = stored.linkedFingerprint ?: return@synchronized Lease(source, stored.account, stored.token,
            stored.policy, stored.refreshToken, stored.expiresAt, stamp, stored.fields)
        val policy = stored.policy ?: return@synchronized null
        val digest = archive?.takeIf { it == stored.linkedArchive } ?: return@synchronized null
        val grant = LegacyAccountLink.grant(app, source, digest, policy)?.takeIf { it.fingerprint == fingerprint }
            ?: return@synchronized null
        Lease(source, stored.account, grant.token, policy, expiresAt = grant.expiresAt, selectionStamp = stamp,
            fields = grant.fields, linkedFingerprint = fingerprint, linkedArchive = digest, current = {
                val now = LegacyAccountLink.grant(app, source, digest, policy)
                now != null && now.fingerprint == fingerprint && now.token == grant.token && now.fields == grant.fields
            })
    }
    private fun decrypt(id: String): Lease {
        val data = read(file(id), 16 * 1024)
        require(data.size >= 30 && data[0] == 1.toByte() && data[1] == 12.toByte()) { "invalid encrypted account record" }
        val key = keys().getKey(alias(id), null) as? SecretKey ?: error("account key unavailable")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, data.copyOfRange(2, 14)))
        cipher.updateAAD("${source.value}:$id".toByteArray(Charsets.UTF_8))
        val value = JSONObject(cipher.doFinal(data.copyOfRange(14, data.size)).toString(Charsets.UTF_8))
        require(value.getString("id") == id) { "account identity mismatch" }
        val policy = value.getJSONObject("policy")
        val domains = policy.getJSONArray("domains")
        val loginDomains = policy.optJSONArray("loginDomains")?.let { arr -> (0 until arr.length()).map { arr.getString(it) }.toSet() } ?: emptySet()
        val policyFields = policy.optJSONArray("fields")?.let { arr -> (0 until arr.length()).map { arr.getString(it) } } ?: emptyList()
        val oauth = policy.optJSONObject("oauth")?.let {
            val scopes = it.getJSONArray("scopes")
            PluginOAuthConfiguration(it.getString("authorizationEndpoint"), it.getString("tokenEndpoint"), it.getString("clientId"),
                (0 until scopes.length()).map { index -> scopes.getString(index) })
        }
        val fields = buildMap {
            value.optJSONObject("fields")?.let { obj ->
                obj.keys().forEach { keyName -> put(keyName, obj.getString(keyName)) }
            }
        }
        return Lease(
            source = source,
            account = Account(id, value.getString("displayName"), value.optString("accountId").takeIf { it.isNotBlank() }),
            token = value.getString("token"),
            policy = PluginAuthentication(
                type = policy.getString("type"),
                header = policy.getString("header"),
                prefix = policy.getString("prefix"),
                domains = (0 until domains.length()).map { domains.getString(it) }.toSet(),
                oauth = oauth,
                fields = policyFields,
                loginDomains = loginDomains,
                cookieHeader = policy.optString("cookieHeader").takeIf { it.isNotBlank() },
                cookieImport = policy.optBoolean("cookieImport", false),
            ),
            refreshToken = if (value.has("refreshToken") && !value.isNull("refreshToken")) value.getString("refreshToken") else null,
            expiresAt = if (value.has("expiresAt") && !value.isNull("expiresAt")) value.getLong("expiresAt") else null,
            fields = fields,
            linkedArchive = value.optString("legacyArchive").takeIf { it.isNotEmpty() },
            linkedFingerprint = value.optString("legacyLink").takeIf { it.isNotEmpty() },
        )
    }
    private fun write(file: AtomicFile, bytes: ByteArray) {
        val out = file.startWrite()
        try { out.write(bytes); file.finishWrite(out) }
        catch (error: Throwable) { file.failWrite(out); throw error }
    }
    private fun read(file: AtomicFile, limit: Int): ByteArray = file.openRead().use { input ->
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(1024)
        while (true) {
            val count = input.read(buffer); if (count < 0) break
            require(out.size() + count <= limit) { "account record too large" }
            out.write(buffer, 0, count)
        }
        out.toByteArray()
    }
    companion object {
        private val lock = Any()
        private fun digest(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 255) }

        fun parseCookieImport(rawCookie: String, allowedFields: Set<String>): Map<String, String> {
            val cleaned = rawCookie.trim().removePrefix("Cookie:").removePrefix("cookie:").trim()
            val result = linkedMapOf<String, String>()
            cleaned.split(';').forEach { segment ->
                val trimmed = segment.trim()
                val eq = trimmed.indexOf('=')
                if (eq > 0) {
                    val key = trimmed.substring(0, eq).trim()
                    val value = trimmed.substring(eq + 1).trim()
                    if (key in allowedFields && value.isNotEmpty() && value.length <= 4096 &&
                        value.all { it.code in 32..126 } && value.none { it in ";\r\n" }) {
                        result[key] = value
                    }
                }
            }
            return result
        }
    }
}
