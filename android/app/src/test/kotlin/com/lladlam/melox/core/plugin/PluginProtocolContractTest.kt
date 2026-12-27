package com.lladlam.melox.core.plugin

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class PluginProtocolContractTest {
    @Test fun androidUsesTheSameManifestAcceptanceFixturesAsSdk() {
        val contract = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) { it.parentFile }
            .map { File(it, "plugin-sdk/test/fixtures/manifest-cases.json") }.first { it.isFile }
        val fixture = JSONObject(contract.readText())
        val base = fixture.getJSONObject("base")
        val cases = fixture.getJSONArray("cases")
        for (index in 0 until cases.length()) {
            val case = cases.getJSONObject(index)
            val input = JSONObject(base.toString())
            val patch = case.getJSONObject("patch")
            patch.keys().forEach { input.put(it, patch.get(it)) }
            val accepted = runCatching { PluginManifestParser.parse(input.toString()) }.isSuccess
            assertEquals(case.getString("name"), case.getBoolean("valid"), accepted)
        }
    }

    @Test fun v1LibraryExclusionNarrowsDispatchButDoesNotWaiveExportValidation() {
        val old = PluginManifestParser.parse("""{"id":"org.example.music","name":"Test","version":"1.0.0","apiVersion":1,"entry":"index.js","capabilities":["userLibrary"]}""")
        val restricted = old.copy(unsupportedLibraryCollections = setOf("savedAlbums"))
        val methods = PluginCapability.UserLibrary.methods
        for (method in methods) {
            assertEquals(true, PluginIpcPolicy.methodAllowed(old, method))
            assertEquals(method != "savedAlbums", PluginIpcPolicy.methodAllowed(restricted, method))
        }
        assertEquals(false, PluginIpcPolicy.methodAllowed(restricted, "resolvePlayback"))
        PluginIpcPolicy.requireDeclaredMethods(restricted, methods)
        assertEquals(true, runCatching { PluginIpcPolicy.requireDeclaredMethods(restricted, methods - "savedAlbums") }.isFailure)
        val v2 = """{"id":"org.example.music","name":"Test","version":"1.0.0","apiVersion":2,"entry":"index.js","capabilities":["userLibrary"],"catalogReads":[]}"""
        assertEquals(2, PluginManifestParser.inspect(v2).apiVersion)
        assertEquals(true, runCatching { PluginManifestParser.inspect(JSONObject(v2).put("unsupportedLibraryCollections", org.json.JSONArray("""["savedAlbums"]""")).toString()) }.isFailure)
    }

    @Test fun everyHostCapabilityRequiresExactlyTheMethodsInThePublishedContract() {
        val schema = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) { it.parentFile }
            .map { File(it, "plugin-sdk/schema/manifest.schema.json") }.first { it.isFile }
        val methods = JSONObject(schema.readText()).getJSONObject("x-capability-methods")
        assertEquals(methods.keys().asSequence().toSet(), PluginCapability.entries.map { it.wireName }.toSet())
        PluginCapability.entries.forEach { capability ->
            val list = methods.getJSONArray(capability.wireName)
            assertEquals(capability.wireName, (0 until list.length()).map { list.getString(it) }.toSet(), capability.methods)
        }
    }
}
