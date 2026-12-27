package com.lladlam.melox.core.plugin

import java.io.ByteArrayOutputStream
import java.net.Proxy
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.concurrent.TimeUnit
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** Fixed host-owned, read-only transport. A guest can provide neither a URI nor a header.
 * Signing/identity specifics belong to an independently reviewed adapter for this exact scope. */
internal class PluginCatalogHttps(
    val scope: CatalogScope, endpoint: String, private val verb: String,
    private val querySchema: CatalogShape.Record, private val bodySchema: CatalogShape.Record?,
    constantHeaders: Map<String,String> = emptyMap(), credentialHeaders: Set<String> = emptySet(),
    private val maxBytes: Int = 96 * 1024,
) {
    private val target = endpoint.toHttpUrl()
    private val fixed = constantHeaders.toMap()
    private val credentials = credentialHeaders.toSet()
    init {
        require(verb in setOf("GET", "POST") && (verb == "POST") == (bodySchema != null))
        require(maxBytes in 1..512*1024)
        require(target.scheme == "https" && target.port == 443 && target.username.isEmpty() && target.password.isEmpty() &&
            target.query == null && target.fragment == null && target.toString() == endpoint &&
            target.encodedPath.matches(Regex("/(?:[A-Za-z0-9._~-]+/)*[A-Za-z0-9._~-]*")) &&
            target.host.contains('.') && target.host.any { it in 'a'..'z' })
        val forbidden = setOf("host","connection","proxy-authorization","transfer-encoding","content-length","content-type",
            "accept-encoding","upgrade","proxy-connection","te","trailer","expect","referer","origin")
        val names = (fixed.keys + credentials).map { it.lowercase(java.util.Locale.ROOT) }
        require(fixed.keys.intersect(credentials).isEmpty() && names.distinct().size == names.size && names.size <= 12)
        require(names.all { it.matches(Regex("[a-z][a-z0-9-]{0,63}")) && it !in forbidden })
        require(fixed.keys.none { it.equals("authorization", true) || it.equals("cookie", true) })
        require(scope.identityPolicy != "anonymous" || credentials.isEmpty())
    }

    interface Identity {
        val scope: CatalogScope
        fun current(): Boolean
        /** Already formed host-held fields for this exact grant, never returned to guest code. */
        fun headers(): Map<String,String>
    }

    /** Prepare only from arguments already bound by CatalogReadAdapter. */
    internal fun plan(query: JSONObject, body: JSONObject?, identity: Identity?): Request {
        require((body != null) == (bodySchema != null))
        val projectedQuery = querySchema.project(query)
        require(projectedQuery.length() == query.length()) { "INVALID_ARGUMENT" }
        val url = target.newBuilder()
        projectedQuery.keys().asSequence().sorted().forEach { key ->
            val value = projectedQuery.get(key)
            require(value is String || value is Long || value is Boolean)
            url.addQueryParameter(key, value.toString())
        }
        val address = url.build()
        require(address.toString().length <= 4096)
        val request = Request.Builder().url(address)
        fixed.forEach { (k,v) -> request.header(k,v) }
        if (identity == null) require(scope.identityPolicy == "anonymous" && credentials.isEmpty())
        else {
            require(scope.identityPolicy != "anonymous" && identity.scope == scope && identity.current()) { "LOGIN_REQUIRED" }
            val headers = identity.headers()
            require(headers.keys == credentials)
            headers.forEach { (k,v) -> require(v.length in 1..8192); request.header(k,v) }
        }
        if (body != null) {
            val projected = requireNotNull(bodySchema).project(body)
            require(projected.length() == body.length()) { "INVALID_ARGUMENT" }
            val raw = projected.toString().also { PluginJson.check(it, 32*1024) }
            request.post(raw.toRequestBody("application/json; charset=utf-8".toMediaType()))
        }
        return request.build()
    }

    internal fun read(query: JSONObject, body: JSONObject?, identity: Identity?, current: () -> Boolean): JSONObject {
        fun active() = current() && identity?.current() != false
        check(active()) { "CANCELLED" }
        val request = plan(query, body, identity)
        val sent = java.util.concurrent.atomic.AtomicBoolean(false)
        val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .callTimeout(5, TimeUnit.SECONDS).dns(PluginPublicDns(setOf(target.host)))
            .addNetworkInterceptor { chain ->
                val outgoing = chain.request()
                require(outgoing.url == request.url && outgoing.method == verb && sent.compareAndSet(false, true)) {
                    "PERMISSION_DENIED"
                }
                check(active()) { "CANCELLED" }
                chain.proceed(outgoing)
            }.build()
        try {
            check(active()) { "CANCELLED" }
            client.newCall(request).execute().use { response ->
                check(active()) { "CANCELLED" }
                require(response.code == 200 && response.request.url == request.url && response.priorResponse == null)
                val contentType = response.body.contentType()
                require(contentType?.type == "application" && (contentType.subtype == "json" || contentType.subtype.endsWith("+json")))
                require(response.body.contentLength() <= maxBytes)
                val bytes = ByteArrayOutputStream()
                response.body.byteStream().use { input ->
                    val block = ByteArray(4096)
                    while (true) {
                        check(active()) { "CANCELLED" }
                        val count = input.read(block); if (count < 0) break
                        require(bytes.size() + count <= maxBytes)
                        bytes.write(block, 0, count)
                    }
                }
                val raw = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes.toByteArray())).toString()
                PluginJson.check(raw, maxBytes)
                check(active()) { "CANCELLED" }
                return JSONObject(raw)
            }
        } finally {
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdown()
        }
    }
}
