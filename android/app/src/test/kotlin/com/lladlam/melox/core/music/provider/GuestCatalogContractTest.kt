package com.lladlam.melox.core.music.provider

import org.junit.Assert.*
import org.junit.Test

class GuestCatalogContractTest {
    @Test fun selectedMethodNeverUsesCompatibilityIfPluginOrResultMissing() {
        val contract = GuestCatalogContract(strictOperations = setOf("home"))
        for (code in listOf(null, "RATE_LIMITED", "INVALID_RESPONSE", "NOT_FOUND"))
            assertFalse(contract.mayUseCompatibility("home", code))
        assertTrue(contract.mayUseCompatibility("albums", "NOT_FOUND"))
    }

    @Test fun oldRateLimitSemanticsAndWireLimitsAreSeparateFromCapabilitySelection() {
        val contract = GuestCatalogContract(songWidth = 50, propagateRateLimit = { it == "songs" })
        assertFalse(contract.mayUseCompatibility("songs", "RATE_LIMITED"))
        assertTrue(contract.mayUseCompatibility("artists", "RATE_LIMITED"))
        assertTrue(contract.mayUseCompatibility("songs", null))
        assertTrue(runCatching { GuestCatalogContract(detailWidth = 101) }.isFailure)
    }
}
