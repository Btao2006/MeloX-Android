package com.lladlam.melox.core.provider.kuwo

import com.lladlam.melox.core.music.provider.PinnedCatalogWindow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class KuwoPrivateCatalogWindowTest {
    @Test fun pluginContinuationCannotFallBackOrUseAnotherAccountOrSelection() = runBlocking {
        val window = PinnedCatalogWindow<String, String>()
        var account = "owner"
        var selected: String? = "approved:selection-1"
        var nativeReads = 0
        var failPlugin = false
        suspend fun page(index: Int) = window.load("12", index, 50, { account }, { selected },
            native = { nativeReads++; "native" }, reviewed = { _, pin -> assertEquals(selected, pin); if (failPlugin) null else "plugin" })
        assertEquals("plugin", page(1))
        failPlugin = true
        assertEquals("CONFLICT", runCatching { page(2) }.exceptionOrNull()?.message)
        failPlugin = false
        selected = "approved:selection-2"
        assertEquals("CONFLICT", runCatching { page(2) }.exceptionOrNull()?.message)
        account = "different-owner"
        assertEquals("CONFLICT", runCatching { page(2) }.exceptionOrNull()?.message)
        assertEquals(0, nativeReads)
    }

    @Test fun firstPageFallbackStaysNativeUntilRefresh() = runBlocking {
        val window = PinnedCatalogWindow<String, String>()
        var available = false
        suspend fun page(index: Int) = window.load(null, index, 30, { "account" }, { "linked" },
            native = { "native" }, reviewed = { _, _ -> "plugin".takeIf { available } })
        assertEquals("native", page(1))
        available = true
        assertEquals("native", page(2))
        assertEquals("plugin", page(1))
        assertEquals("plugin", page(2))
    }

    @Test fun switchingSelectionDuringFirstReadDoesNotSilentlyReturnNativeResults() = runBlocking {
        val window = PinnedCatalogWindow<String, String>()
        var selection: String? = "approved:slot-a"
        var nativeReads = 0
        val first = runCatching {
            window.load("7", 1, 20, { "same-user" }, { selection }, native = { nativeReads++; "native" }) { _, pin ->
                assertEquals("approved:slot-a", pin)
                selection = "approved:slot-b"
                "stale"
            }
        }
        assertEquals("CANCELLED", first.exceptionOrNull()?.message)
        assertEquals(0, nativeReads)
    }

    @Test fun aPinnedNativeContinuationDoesNotReopenThePluginVault() = runBlocking {
        val window = PinnedCatalogWindow<String, String>()
        var unreadable = false
        suspend fun read(page: Int) = window.load("7", page, 20, { "same-user" }, {
            check(!unreadable)
            null
        }, native = { "native" }, reviewed = { _, _ -> error("No selected plugin") })
        assertEquals("native", read(1))
        unreadable = true
        assertEquals("native", read(2))
    }

}
