package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.plugin.PluginAccountVault
import com.lladlam.melox.core.plugin.PluginPackageTrust

/** No access to transport/runtime. An absent mode is unsupported, never guest authorization. */
internal class ReviewedMediaAccount(
    val captureTaskStamp: () -> (String) -> String,
    val bindUnlinked: (() -> () -> Boolean)? = null,
    val matchesLinked: ((PluginAccountVault.Lease) -> Boolean)? = null,
)

/** Keep legacy saved-task identity byte-for-byte, without exposing the native identity to the router. */
internal fun capturedMediaTaskStamp(source: MusicSource, identity: String): (String) -> String = { selection ->
    PluginPackageTrust.sha256("${source.storageValue}\n$identity\n$selection".toByteArray())
}
