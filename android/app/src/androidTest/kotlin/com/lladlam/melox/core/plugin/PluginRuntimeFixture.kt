package com.lladlam.melox.core.plugin

/** Direct worker harness; manager lifecycle tests deliberately use the production constructor. */
internal fun fixtureRuntime(context: android.content.Context, plugin: PluginArchiveReader.Package): PluginRuntime =
    PluginRuntime(context, plugin).apply { publishInstallation(plugin.archiveSha256) { true } }
