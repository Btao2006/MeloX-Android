package com.lladlam.melox.core.plugin

import com.lladlam.melox.core.network.singleUse
import com.lladlam.melox.core.network.readBoundedBytes
import java.net.InetAddress
import java.net.Proxy
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.buffer
import org.json.JSONArray
import org.json.JSONObject

/** V1 permissions remain origin-based, but an individual broker belongs to one host entry point. */
internal enum class PluginBrokerUse {
    Http, ResolvingHttp, Playback, Download, Artwork, OAuthExchange, OAuthRefresh, Validation;
    val http get() = this == Http || this == ResolvingHttp
    val media get() = this == Playback || this == Download || this == ResolvingHttp
}

/** Per-invocation broker. Never shares the app's cookies, interceptors, proxy or authenticators. */
class PluginHttpBroker internal constructor(
    private val manifest: PluginManifest,
    private val credential: PluginAccountVault.Lease? = null,
    private val lanOrigin: HttpUrl? = null,
    private val lanCredentialValue: String? = null,
    private val loginJar: MutableMap<String, String>? = null,
    private val use: PluginBrokerUse = PluginBrokerUse.Http,
    private val accountCurrent: () -> Boolean = { true },
) : java.io.Closeable {
    internal constructor(
        manifest: PluginManifest,
        credential: PluginAccountVault.Lease? = null,
        lanOrigin: HttpUrl? = null,
        lanCredentialValue: String? = null,
        use: PluginBrokerUse = PluginBrokerUse.Http,
        accountCurrent: () -> Boolean = { true },
    ) : this(manifest, credential, lanOrigin, lanCredentialValue, null, use, accountCurrent)

    init { require(manifest.apiVersion == 1) { "unsupported legacy broker protocol" }; require(credential == null || credential.source == manifest.sourceId) { "credential source mismatch" } }
    private val requests = AtomicInteger()
    private val calls = java.util.concurrent.ConcurrentHashMap.newKeySet<Call>()
    @Volatile private var closed = false
    private val baseClient = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .callTimeout(5, TimeUnit.SECONDS)
        .connectTimeout(3, TimeUnit.SECONDS).readTimeout(3, TimeUnit.SECONDS)
        .dns(if (lanOrigin == null) PluginPublicDns(manifest.networkDomains) else okhttp3.Dns { host ->
            require(host == lanOrigin.host && PluginLan.isPrivateIpv4(host)) { "PERMISSION_DENIED" }
            listOf(InetAddress.getByName(host))
        }).build()
    private val client = if (lanOrigin?.scheme == "http")
        com.lladlam.melox.core.network.RestrictedHttpClient.create(baseClient, followRedirects = false) else baseClient

    fun request(json: String): String {
        require(use.http) { "PERMISSION_DENIED" }
        check(!closed) { "plugin request cancelled" }
        require(json.toByteArray(Charsets.UTF_8).size <= 48 * 1024) { "request too large" }
        PluginJson.check(json, 48 * 1024)
        val input = JSONObject(json)
        require(input.opt("url") is String && (!input.has("method") || input.opt("method") is String) &&
            (!input.has("body") || input.opt("body") is String) && (!input.has("headers") || input.opt("headers") is JSONObject) &&
            (!input.has("bindings") || input.opt("bindings") is JSONArray) && (!input.has("jar") || input.opt("jar") is String) &&
            (!input.has("responseEncoding") || input.opt("responseEncoding") is String)) {
            "invalid HTTP request model"
        }
        val responseEncoding = input.optString("responseEncoding", "utf8")
        require(responseEncoding in setOf("utf8", "base64")) { "invalid responseEncoding" }
        val wantsCredential = if (input.has("credential")) {
            require(input.getString("credential") == "active") { "unknown credential reference" }
            true
        } else false
        val wantsJar = if (input.has("jar")) {
            require(input.getString("jar") == "login" && loginJar != null) { "login jar is not available" }
            true
        } else false
        require(!(wantsCredential && wantsJar)) { "cannot mix active credential and login jar" }
        val responseLimit = responseLimit(input)
        val rawUrl = input.getString("url")
        val rawAuthority = rawUrl.substringAfter("://", "").substringBefore('/').substringBefore('?').substringBefore('#')
        require(rawAuthority.isNotEmpty() && !rawAuthority.contains('{') && !rawAuthority.contains('}')) { "invalid URL" }
        var method = input.optString("method", "GET")
        val accountWrite = method in setOf("PUT", "DELETE") && !manifest.usesLan && wantsCredential &&
            manifest.authentication?.type in setOf("apiToken", "oauth2Pkce", "session")
        require(method == "GET" || method == "POST" || accountWrite ||
            (method == "DELETE" && manifest.usesLan && wantsCredential)) { "unsupported HTTP method" }
        val rawBody = input.optString("body", "")
        require(rawBody.toByteArray(Charsets.UTF_8).size <= 32 * 1024) { "request body too large" }
        var rawHeaders = input.optJSONObject("headers") ?: JSONObject()
        require(rawHeaders.length() <= 32) { "too many request headers" }
        val rawBindings = input.optJSONArray("bindings")

        val initialPreviewUrl = rawUrl.substringBefore('?').substringBefore('#').toHttpUrl()
        authorize(initialPreviewUrl)
        if (wantsCredential && lanOrigin == null) {
            val auth = manifest.authentication ?: error("credential permission denied")
            require(auth.type in setOf("apiToken", "oauth2Pkce", "session") && initialPreviewUrl.host in auth.domains) { "PERMISSION_DENIED" }
        }
        val jarHosts = manifest.loginJarHost?.let { setOf(it) }
            ?: manifest.authentication?.let { it.domains + it.loginDomains }.orEmpty()
        if (wantsJar) {
            val auth = manifest.authentication ?: error("login jar permission denied")
            require(auth.type in setOf("apiToken", "session") && initialPreviewUrl.host in jarHosts) {
                "PERMISSION_DENIED"
            }
        }

        val authFields = if (wantsCredential && lanOrigin == null) activeAuthFields() else null
        val jarSnapshot = if (wantsJar) synchronized(loginJar!!) { loginJar.toMap() } else null
        val cryptoContext = PluginBrokerCrypto.Context(
            nowMillis = System.currentTimeMillis(),
            authFields = authFields,
            jarCookies = jarSnapshot,
            authAllowed = wantsCredential && lanOrigin == null &&
                manifest.authentication?.let { initialPreviewUrl.host in it.domains } == true,
            jarAllowed = wantsJar && initialPreviewUrl.host in jarHosts,
        )
        val vars = PluginBrokerCrypto.evaluateBindings(rawBindings, cryptoContext)
        val (resolvedUrlString, urlUsedSecret) = PluginBrokerCrypto.resolve(rawUrl, cryptoContext, vars)
        var url = resolvedUrlString.toHttpUrl()
        require(url.scheme == initialPreviewUrl.scheme && url.host == initialPreviewUrl.host &&
            url.port == initialPreviewUrl.port && url.username.isEmpty() && url.password.isEmpty()) { "PERMISSION_DENIED" }
        val (body, bodyUsedSecret) = PluginBrokerCrypto.resolve(rawBody, cryptoContext, vars)
        require(body.toByteArray(Charsets.UTF_8).size <= 32 * 1024) { "request body too large" }
        var usedSecret = wantsCredential || urlUsedSecret || bodyUsedSecret || vars.isNotEmpty()

        val resolvedHeadersList = buildList {
            rawHeaders.keys().forEach { name ->
                require(rawHeaders.opt(name) is String) { "HTTP header must be a string" }
                require(name.lowercase(Locale.ROOT) !in FORBIDDEN_HEADERS &&
                    !name.equals("Cookie", ignoreCase = true) &&
                    (lanOrigin == null || !name.equals(manifest.lanTokenHeader, ignoreCase = true))) { "forbidden request header" }
                val (resolvedVal, headerSecret) = PluginBrokerCrypto.resolve(rawHeaders.getString(name), cryptoContext, vars)
                if (headerSecret) usedSecret = true
                require(resolvedVal.length <= 4096 && '\r' !in resolvedVal && '\n' !in resolvedVal) { "request header too large" }
                add(name to resolvedVal)
            }
        }

        val mediaType = resolveContentType(resolvedHeadersList)
        var sendHeaders = resolvedHeadersList.filterNot { it.first.equals("Content-Type", ignoreCase = true) }

        repeat(4) { redirect ->
            authorize(url)
            check(accountCurrent()) { "plugin account changed" }
            require(requests.incrementAndGet() <= MAX_REQUESTS) { "plugin request quota exceeded" }
            val builder = Request.Builder().url(url)
            sendHeaders.forEach { (name, value) -> builder.header(name, value) }
            if (wantsCredential) {
                val (name, value) = credentialHeader(url, cryptoContext, vars)
                builder.header(name, value)
            } else if (wantsJar) {
                val cookieString = synchronized(loginJar!!) {
                    loginJar.entries.filter { it.value.isNotEmpty() }
                        .joinToString("; ") { (k, v) -> "$k=$v" }
                }
                if (cookieString.isNotEmpty()) builder.header("Cookie", cookieString)
            }
            when (method) {
                "POST" -> builder.post(body.toRequestBody(mediaType).singleUse())
                "PUT" -> builder.put(body.toRequestBody(mediaType).singleUse())
                "DELETE" -> {
                    builder.method("DELETE", body.toRequestBody(if (body.isEmpty()) null else mediaType).singleUse())
                }
            }
            val call = client.newCall(builder.build())
            calls.add(call)
            try {
                check(!closed && accountCurrent()) { "plugin request cancelled" }
                call.execute().use { response ->
                    if (wantsJar) {
                        captureSetCookies(response.headers.values("Set-Cookie"))
                    }
                    if (response.code in setOf(301, 302, 303, 307, 308)) {
                        val canFollowJar = wantsJar && !wantsCredential && !usedSecret && redirect < 3
                        val canFollowPublic = !wantsJar && lanOrigin == null && !accountWrite && !usedSecret && redirect < 3 &&
                            !(wantsCredential && manifest.authentication?.header.equals("Cookie", ignoreCase = true))
                        if (canFollowJar) {
                            val rawLocation = response.header("Location")
                            val next = rawLocation?.let(url::resolve)
                            val allowedJarHosts = jarHosts
                            if (next != null && next.scheme == "https" && next.port == 443 &&
                                next.username.isEmpty() && next.password.isEmpty() && next.host in allowedJarHosts &&
                                next.toString().length <= 4096) {
                                if (next.host != url.host) sendHeaders = emptyList()
                                if (response.code == 303 || (method == "POST" && response.code in setOf(301, 302))) method = "GET"
                                url = next
                                return@use
                            }
                            // Stop redirect outside allowed login whitelist while preserving captured cookies.
                            return buildResponseJson(response, responseLimit, responseEncoding)
                        }
                        require(canFollowPublic) { "too many redirects" }
                        val next = url.resolve(response.header("Location") ?: error("redirect missing location"))
                            ?: error("invalid redirect")
                        authorize(next)
                        if (next.host != url.host) sendHeaders = emptyList()
                        if (response.code == 303 || (method == "POST" && response.code in setOf(301, 302))) method = "GET"
                        url = next
                    } else {
                        return buildResponseJson(response, responseLimit, responseEncoding)
                    }
                }
            } finally { calls.remove(call) }
        }
        error("too many redirects")
    }

    private fun buildResponseJson(response: okhttp3.Response, responseLimit: Int, responseEncoding: String = "utf8"): String {
        val effectiveLimit = if (responseEncoding == "base64") minOf(responseLimit, 90 * 1024) else responseLimit
        val rawBytes = response.body.byteStream().use { stream ->
            stream.readBoundedBytes(effectiveLimit)
        }
        val bodyText = if (responseEncoding == "base64") {
            java.util.Base64.getEncoder().encodeToString(rawBytes)
        } else {
            rawBytes.toString(Charsets.UTF_8)
        }
        val responseHeaders = JSONObject()
        response.headers.names().filterNot { it.equals("set-cookie", ignoreCase = true) }.forEach {
            responseHeaders.put(it, response.header(it))
        }
        check(accountCurrent()) { "plugin account changed" }
        return JSONObject().put("status", response.code).put("headers", responseHeaders)
            .put("body", bodyText).toString()
    }

    private fun captureSetCookies(setCookieHeaders: List<String>) {
        val jar = loginJar ?: return
        synchronized(jar) {
            setCookieHeaders.forEach { header ->
                val segments = header.split(';')
                val pair = segments.firstOrNull()?.trim()?.split('=', limit = 2) ?: return@forEach
                if (pair.size != 2) return@forEach
                val name = pair[0].trim()
                val value = pair[1].trim()
                if (!name.matches(Regex("[A-Za-z0-9_.-]{1,128}"))) return@forEach
                val deleteCookie = value.isEmpty() || segments.drop(1).any {
                    it.trim().equals("Max-Age=0", ignoreCase = true) ||
                        it.trim().startsWith("Max-Age=-", ignoreCase = true)
                }
                if (deleteCookie) {
                    jar.remove(name)
                } else if (value.length <= 4096 && value.all { it.code in 32..126 } && value.none { it in ";\r\n" }) {
                    if (name in jar || jar.size < 32) jar[name] = value
                }
            }
        }
    }

    private fun activeAuthFields(): Map<String, String> {
        val auth = manifest.authentication ?: error("credential permission denied")
        val lease = credential ?: error("LOGIN_REQUIRED")
        require(lease.policy == auth) { "AUTH_EXPIRED" }
        check(lease.expiresAt == null || lease.expiresAt > System.currentTimeMillis()) { "AUTH_EXPIRED" }
        return when (auth.type) {
            "session" -> lease.fields.also { require(LegacyAccountLink.validFields(manifest.sourceId, it)) }
            "apiToken", "oauth2Pkce" -> mapOf("token" to lease.token)
            else -> error("credential permission denied")
        }
    }

    private fun resolveContentType(headers: List<Pair<String, String>>): MediaType {
        val explicit = headers.lastOrNull { it.first.equals("Content-Type", ignoreCase = true) }?.second
            ?: return "application/json; charset=utf-8".toMediaType()
        val base = explicit.substringBefore(';').trim().lowercase(Locale.ROOT)
        require(base in ALLOWED_CONTENT_TYPES) { "unsupported Content-Type" }
        return explicit.toMediaType()
    }

    private val mediaDnsClient = if (lanOrigin == null && manifest.mediaDomainSuffixes.isNotEmpty()) {
        baseClient.newBuilder()
            .dns(PluginPublicDns(manifest.networkDomains, manifest.mediaDomainSuffixes))
            .build()
    } else baseClient

    private fun authorize(url: HttpUrl, allowMediaSuffix: Boolean = false) {
        if (manifest.usesLan) {
            require(PluginLan.matches(lanOrigin, url) && url.toString().length <= 4096) { "PERMISSION_DENIED" }
            return
        }
        val allowed = if (allowMediaSuffix) {
            PluginPublicDns.matches(url.host, manifest.networkDomains, manifest.mediaDomainSuffixes)
        } else {
            url.host in manifest.networkDomains
        }
        require(url.scheme == "https" && url.port == 443 && url.username.isEmpty() && url.password.isEmpty() &&
            allowed && url.toString().length <= 4096
        ) { "PERMISSION_DENIED" }
    }

    fun authorizeMediaUrl(url: String) {
        require(use.media) { "PERMISSION_DENIED" }
        authorize(url.toHttpUrl(), allowMediaSuffix = true)
    }

    /** LAN artwork uses the origin-bound credential. Public artwork remains anonymous. */
    internal fun imageBytes(url: String): ByteArray {
        require(use == PluginBrokerUse.Artwork) { "PERMISSION_DENIED" }
        val destination = url.toHttpUrl()
        authorize(destination)
        check(!closed && accountCurrent())
        val request = Request.Builder().url(destination)
        if (lanOrigin != null) {
            val (name, value) = credentialHeader(destination)
            request.header(name, value)
        }
        val call = client.newCall(request.build())
        calls.add(call)
        try {
            check(!closed && accountCurrent()) { "CANCELLED" }
            call.execute().use { response ->
                require(response.code == 200 && response.header("Content-Type")?.substringBefore(';')?.lowercase() in
                    setOf("image/png", "image/jpeg", "image/webp")) { "unsupported artwork response" }
                val body = requireNotNull(response.body)
                require(body.contentLength() <= 2 * 1024 * 1024) { "artwork too large" }
                val out = java.io.ByteArrayOutputStream()
                body.byteStream().use { input ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val count = input.read(buffer); if (count < 0) break
                        require(out.size() + count <= 2 * 1024 * 1024) { "artwork too large" }
                        check(!closed && accountCurrent())
                        out.write(buffer, 0, count)
                    }
                }
                return out.toByteArray()
            }
        } finally { calls.remove(call) }
    }

    /** Host-only OAuth exchange; plugin JS has no access to form fields or the token response. */
    internal fun tokenRequest(url: String, fields: Map<String, String>): JSONObject {
        require(when (use) {
            PluginBrokerUse.OAuthExchange -> fields["grant_type"] == "authorization_code"
            PluginBrokerUse.OAuthRefresh -> fields["grant_type"] == "refresh_token"
            else -> false
        }) { "PERMISSION_DENIED" }
        val destination = url.toHttpUrl()
        authorize(destination)
        check(!closed && accountCurrent()) { "plugin session revoked" }
        require(destination.toString() == manifest.authentication?.oauth?.tokenEndpoint) { "invalid token endpoint" }
        val body = okhttp3.FormBody.Builder().apply { fields.forEach { (name, value) -> add(name, value) } }.build()
        val call = client.newCall(Request.Builder().url(destination).post(body).build())
        calls.add(call)
        try {
            check(!closed && accountCurrent()) { "CANCELLED" }
            call.execute().use { response ->
                check(response.code == 200) { "OAuth token exchange failed" }
                val output = java.io.ByteArrayOutputStream()
                requireNotNull(response.body).byteStream().use { input ->
                    val buffer = ByteArray(4096)
                    while (true) {
                        val count = input.read(buffer); if (count < 0) break
                        require(output.size() + count <= 16 * 1024) { "OAuth response too large" }
                        output.write(buffer, 0, count)
                    }
                }
                check(!closed && accountCurrent()) { "plugin session revoked" }
                val raw = output.toString("UTF-8")
                PluginJson.check(raw, 16 * 1024)
                return JSONObject(raw)
            }
        } finally { calls.remove(call) }
    }

    /** Progressive media can stream longer than API requests; redirects stay disabled. */
    private fun credentialHeader(
        url: HttpUrl,
        cryptoContext: PluginBrokerCrypto.Context? = null,
        vars: Map<String, String> = emptyMap(),
    ): Pair<String, String> {
        check(accountCurrent()) { "plugin account changed" }
        if (lanOrigin != null) {
            authorize(url)
            return (manifest.lanTokenHeader ?: "Cookie") to (lanCredentialValue ?: error("LOGIN_REQUIRED"))
        }
        val auth = manifest.authentication ?: error("credential permission denied")
        require(auth.type in setOf("apiToken", "oauth2Pkce", "session") && url.host in auth.domains) { "PERMISSION_DENIED" }
        val lease = credential ?: error("LOGIN_REQUIRED")
        require(lease.policy == auth) { "AUTH_EXPIRED" }
        check(lease.expiresAt == null || lease.expiresAt > System.currentTimeMillis()) { "AUTH_EXPIRED" }
        if (auth.type == "session") {
            auth.cookieHeader?.let { template ->
                val resolved = template.replace(Regex("\\{\\{([A-Za-z0-9_.-]{1,64})\\}\\}")) { match ->
                    val key = match.groupValues[1]
                    lease.fields[key] ?: ""
                }
                val ctx = cryptoContext ?: PluginBrokerCrypto.Context(
                    nowMillis = System.currentTimeMillis(),
                    authFields = lease.fields,
                    jarCookies = null,
                    authAllowed = true,
                    jarAllowed = false,
                )
                val finalCookie = PluginBrokerCrypto.resolve(resolved, ctx, vars).first
                    .split(';')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() && !it.endsWith("=") }
                    .joinToString("; ")
                require(finalCookie.none { it in "\r\n" }) { "invalid cookie header" }
                return "Cookie" to finalCookie
            }
            val firstField = auth.fields.firstOrNull()?.let { lease.fields[it] } ?: error("AUTH_EXPIRED")
            return auth.header to (auth.prefix + firstField)
        }
        if (auth.header.equals("Cookie", ignoreCase = true)) {
            require(lease.token.none { it in ";,\\\"" }) { "invalid cookie token" }
        }
        return auth.header to (auth.prefix + lease.token)
    }

    fun mediaClient(credentialRequested: Boolean = false): OkHttpClient {
        require(use.media) { "PERMISSION_DENIED" }
        return (if (credentialRequested) baseClient else mediaDnsClient).newBuilder().callTimeout(0, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS).addInterceptor { chain ->
            val call = chain.call()
            calls.add(call)
            try {
                check(!closed && accountCurrent()) { "plugin media session revoked" }
                authorize(chain.request().url, allowMediaSuffix = !credentialRequested)
                val request = if (credentialRequested && lanOrigin != null) {
                    val (name, value) = credentialHeader(chain.request().url)
                    chain.request().newBuilder().header(name, value).build()
                } else chain.request()
                val response = chain.proceed(request)
                val body = response.body
                if (body == null) {
                    calls.remove(call)
                    response
                } else {
                    val guarded = object : okio.ForwardingSource(body.source()) {
                        override fun read(sink: okio.Buffer, byteCount: Long): Long {
                            if (closed || !accountCurrent()) {
                                call.cancel()
                                throw java.io.IOException("plugin media session revoked")
                            }
                            return try {
                                val count = super.read(sink, byteCount)
                                if (closed || !accountCurrent()) {
                                    call.cancel()
                                    throw java.io.IOException("plugin media session revoked")
                                }
                                if (count == -1L) calls.remove(call)
                                count
                            } catch (error: Throwable) { calls.remove(call); throw error }
                        }
                        override fun close() {
                            try { super.close() } finally { calls.remove(call) }
                        }
                    }.buffer()
                    response.newBuilder().body(object : okhttp3.ResponseBody() {
                        override fun contentType() = body.contentType()
                        override fun contentLength() = body.contentLength()
                        override fun source() = guarded
                    }).build()
                }
            } catch (error: Throwable) { calls.remove(call); throw error }
        }.addNetworkInterceptor { chain ->
            if (lanOrigin == null) authorize(chain.request().url, allowMediaSuffix = !credentialRequested)
            check(!closed && accountCurrent()) { "plugin account changed" }
            val request = if (credentialRequested && lanOrigin == null) {
                val (name, value) = credentialHeader(chain.request().url)
                chain.request().newBuilder().header(name, value).build()
            } else chain.request()
            val response = chain.proceed(request)
            if (closed || !accountCurrent()) {
                response.close()
                throw java.io.IOException("plugin media session revoked")
            }
            if (PluginMediaFormats.unsupportedMime(response.header("Content-Type").orEmpty())) {
                response.close()
                throw java.io.IOException("UNSUPPORTED_MEDIA_FORMAT")
            }
            response
        }.build().let { mediaClient ->
            if (lanOrigin?.scheme == "http") com.lladlam.melox.core.network.RestrictedHttpClient.create(mediaClient, followRedirects = false) else mediaClient
        }
    }

    override fun close() {
        closed = true
        calls.forEach(Call::cancel)
        client.connectionPool.evictAll()
        client.dispatcher.executorService.shutdown()
    }

    companion object {
        private const val MAX_REQUESTS = 16
        private val ALLOWED_CONTENT_TYPES = setOf("application/json", "application/x-www-form-urlencoded", "text/plain")

        internal fun responseLimit(input: JSONObject): Int {
            if (!input.has("maxResponseBytes")) return 64 * 1024
            val bytes = input.get("maxResponseBytes")
            require(bytes is Int && bytes in 1..96 * 1024) { "invalid HTTP response limit" }
            return bytes
        }

        private val FORBIDDEN_HEADERS = setOf("host", "connection", "content-length", "transfer-encoding", "proxy-authorization", "proxy-connection", "upgrade")
        fun isPublicAddress(address: InetAddress): Boolean = PluginPublicDns.isPublicAddress(address)
    }
}
