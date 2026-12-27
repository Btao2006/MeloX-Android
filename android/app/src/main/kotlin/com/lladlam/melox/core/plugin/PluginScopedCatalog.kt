package com.lladlam.melox.core.plugin

import org.json.JSONArray
import org.json.JSONObject

/** Per-entry, revisioned authorities. Not interchangeable with a V1 origin permission.
 * IDs are opaque: the package cannot provide a URL, header, credential or projection schema. */
internal data class CatalogScope(
    val source: String, val digest: String, val capability: String, val entry: String,
    val operation: String, val revision: Int, val identityPolicy: String, val descriptorSha256: String? = null,
) {
    init {
        require(source.matches(Regex("plugin:[a-z][a-z0-9.-]{2,127}")))
        require(digest.matches(Regex("[0-9a-f]{64}")))
        require(listOf(capability, entry, operation, identityPolicy).all {
            it.matches(Regex("[a-zA-Z][a-zA-Z0-9.-]{0,99}"))
        })
        require(revision > 0 && (descriptorSha256 == null || descriptorSha256.matches(Regex("[0-9a-f]{64}"))))
    }
}

/** No inferred trust, even for a subset under the same source with a different archive digest. */
internal class CatalogApproval(scopes: Collection<CatalogScope>) {
    internal val grants: Set<CatalogScope> = java.util.Collections.unmodifiableSet(scopes.toSet())
    init { require(grants.size == scopes.size && grants.size <= 64) }
    fun covers(request: CatalogApproval) = grants.containsAll(request.grants)
}

/** A host read adapter plans from the frozen original entry arguments, not from a guest request.
 * The adapter captures its own native account/session generation and projects a bounded response;
 * the raw HTTP response/headers or native credentials must never be returned as data. */
internal interface CatalogReadAdapter {
    val scope: CatalogScope
    val output: CatalogShape.Record
    val maxCalls: Int
    fun bind(entryArguments: JSONArray): CatalogBoundRead
}

internal interface CatalogBoundRead {
    // Only opaque IDs, page/size, etc. The record is recreated from host inputs and detached at open.
    val expectedArguments: Map<String, Any>
    fun isCurrent(): Boolean
    fun read(current: () -> Boolean): JSONObject
}

/** Allow-list the actual fields leaving the host instead of forwarding native/provider JSON. */
internal sealed interface CatalogShape {
    fun project(value: Any): Any
    class Text(private val max: Int) : CatalogShape {
        init { require(max in 1..65536) }
        override fun project(value: Any): String = (value as? String)?.takeIf { it.length <= max } ?: error("INVALID_PLUGIN_RESULT")
    }
    data object Flag : CatalogShape {
        override fun project(value: Any): Boolean = value as? Boolean ?: error("INVALID_PLUGIN_RESULT")
    }
    class Integer(private val min: Long, private val max: Long) : CatalogShape {
        init { require(min <= max) }
        override fun project(value: Any): Long {
            require(value is Int || value is Long)
            return (value as Number).toLong().also { require(it in min..max) }
        }
    }
    class Items(private val item: CatalogShape, private val limit: Int) : CatalogShape {
        init { require(limit in 1..1000) }
        override fun project(value: Any): JSONArray {
            require(value is JSONArray && value.length() <= limit)
            return JSONArray().apply { for (i in 0 until value.length()) put(item.project(value.get(i))) }
        }
    }
    class Record(required: Map<String, CatalogShape>, optional: Map<String, CatalogShape> = emptyMap()) : CatalogShape {
        private val fields = required + optional
        private val mandatory = required.keys.toSet()
        init { require(fields.size == required.size + optional.size && fields.size <= 64) }
        override fun project(value: Any): JSONObject {
            require(value is JSONObject && mandatory.all(value::has))
            // Copy only schema-selected properties; never echo extra backend fields.
            return JSONObject().apply {
                for ((key, shape) in fields) if (value.has(key)) put(key, shape.project(value.get(key)))
            }
        }
    }
}

/** There is purposely no default registry or public constructor that supplies a grant. */
internal class PluginScopedCatalog private constructor(
    private val currentInstallation: () -> Boolean, private val bound: Map<String, Binding>,
) {
    private class Binding(val adapter: CatalogReadAdapter, val port: CatalogBoundRead) {
        val expected = port.expectedArguments.toMap()
        var calls = 0
        init {
            require(adapter.maxCalls in 1..32 && expected.size <= 16)
            require(expected.all { (k, v) -> k.length in 1..64 && (v is String && v.length <= 4096 || v is Int || v is Boolean) })
        }
    }

    private val revoked = java.util.concurrent.atomic.AtomicBoolean(false)
    fun isCurrent(): Boolean {
        if (revoked.get()) return false
        if (!currentInstallation() || bound.values.any { !it.port.isCurrent() }) revoked.set(true)
        return !revoked.get()
    }
    val available get() = bound.isNotEmpty() && isCurrent()

    @Synchronized fun read(message: JSONObject, waiting: () -> Boolean = { true }): JSONObject {
        require(message.length() == 3 && message.opt("operation") == "catalogRead")
        val target = bound[message.opt("id") as? String] ?: error("PERMISSION_DENIED")
        val args = message.optJSONObject("args") ?: error("INVALID_ARGUMENT")
        require(args.length() == target.expected.size && target.expected.all { (k, v) -> args.opt(k) == v }) { "INVALID_ARGUMENT" }
        fun current() = waiting() && isCurrent()
        check(current()) { "CANCELLED" }
        check(++target.calls <= target.adapter.maxCalls) { "RATE_LIMITED" }
        val data = target.port.read(::current)
        check(current()) { "CANCELLED" }
        val projected = target.adapter.output.project(data)
        val result = JSONObject().put("status", 200).put("data", projected)
        PluginJson.check(result.toString(), 112 * 1024)
        check(current()) { "CANCELLED" }
        return result
    }

    companion object {
        /** Installation admission remains a separate, fail-closed decision. A V1 caller never qualifies. */
        fun open(apiVersion: Int, source: String, digest: String, capability: String, entry: String,
            entryArguments: JSONArray, currentInstallation: () -> Boolean, approval: CatalogApproval,
            requested: CatalogApproval, adapters: Collection<CatalogReadAdapter>): PluginScopedCatalog {
            require(apiVersion == 2 && approval.covers(requested)) { "PERMISSION_DENIED" }
            require(requested.grants.all { it.source == source && it.digest == digest }) { "PERMISSION_DENIED" }
            val byScope = adapters.associateBy { it.scope }
            require(byScope.size == adapters.size && requested.grants.all(byScope::containsKey)) { "UNKNOWN_CATALOG_POLICY" }
            val grants = requested.grants.filter { it.capability == capability && it.entry == entry }
            require(grants.distinctBy { it.operation }.size == grants.size) { "AMBIGUOUS_CATALOG_POLICY" }
            val args = entryArguments.toString().also { PluginJson.check(it) }
            check(currentInstallation()) { "CANCELLED" }
            val bound = grants.associate { scope ->
                val adapter = byScope.getValue(scope)
                scope.operation to Binding(adapter, adapter.bind(JSONArray(args)))
            }
            check(currentInstallation()) { "CANCELLED" }
            return PluginScopedCatalog(currentInstallation, bound)
        }
    }
}
