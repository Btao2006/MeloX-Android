package com.lladlam.melox.core.download

import java.io.IOException
import kotlinx.coroutines.CancellationException
import org.junit.Assert.*
import org.junit.Test

class JellyfinDownloadFallbackTest {
    @Test fun losingSelectionDuringTransferRetriesOnceWhenAccountStillMatches() {
        assertTrue(shouldRestartJellyfinDownload(IOException(), false, { false }, { true }))
        assertFalse(shouldRestartJellyfinDownload(IOException(), true, { false }, { true }))
    }

    @Test fun restartedDownloadNeverCrossesAccountsOrRetriesAUserCancellation() {
        assertFalse(shouldRestartJellyfinDownload(IOException(), false, { false }, { false }))
        assertFalse(shouldRestartJellyfinDownload(CancellationException(), false, { false }, { true }))
    }

    @Test fun ordinaryPluginAndNativeFailuresAreNotRetried() {
        assertFalse(shouldRestartJellyfinDownload(IOException(), false, { true }, { true }))
        assertFalse(shouldRestartJellyfinDownload(IOException(), false, null, { true }))
    }
}
