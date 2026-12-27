package com.lladlam.melox.core.provider.netease

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class NeteaseLibrarySessionTest {
    @Test fun stableSessionReturnsItsSnapshot() = runBlocking {
        assertEquals(listOf("song"), withNeteaseLibrarySession({ "account-a" }) { cookie ->
            assertEquals("account-a", cookie())
            listOf("song")
        })
    }

    @Test fun cannotRequestDetailsWithAnAccountDifferentFromTheProfile() {
        var account = "first"
        var requested = false
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                withNeteaseLibrarySession({ account }) { cookie ->
                    assertEquals("first", cookie())
                    account = "other"
                    cookie()
                    requested = true
                }
            }
        }
        assertFalse(requested)
    }

    @Test fun switchDuringLastReadDoesNotPublishOldSnapshot() {
        var account = "first"
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                withNeteaseLibrarySession({ account }) { cookie ->
                    cookie()
                    account = ""
                    listOf("old favorite")
                }
            }
        }
    }
}
