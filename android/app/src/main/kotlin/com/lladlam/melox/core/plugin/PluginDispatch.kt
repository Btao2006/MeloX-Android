package com.lladlam.melox.core.plugin

import org.json.JSONArray

/** Immutable host-side invocation identity. Guest IPC cannot replace its inputs, entry, or installation. */
internal class PluginDispatch private constructor(
    val archiveDigest: String,
    val method: String,
    val capability: PluginCapability?,
    private val argumentJson: String,
    private val current: () -> Boolean,
) {
    val validating get() = method == "__validate"
    fun arguments() = JSONArray(argumentJson)
    fun isCurrent() = current()

    companion object {
        fun capture(
            plugin: PluginArchiveReader.Package, method: String, args: JSONArray,
            requested: PluginCapability?, current: () -> Boolean,
        ): PluginDispatch {
            require(PluginIpcPolicy.methodAllowed(plugin.manifest, method)) { "UNSUPPORTED_OPERATION" }
            val matching = plugin.manifest.capabilities.filter { method in it.methods }
            require(requested == null || requested in matching) { "PERMISSION_DENIED" }
            // An ambiguous legacy method is still callable, but it cannot confer a specific future capability.
            val capability = requested ?: matching.singleOrNull()
            val encoded = args.toString()
            require(encoded.toByteArray(Charsets.UTF_8).size <= PluginIsolatedService.MAX_BYTES) { "arguments too large" }
            check(current()) { "CANCELLED" }
            return PluginDispatch(plugin.archiveSha256, method, capability, encoded, current)
        }
    }
}
