package com.lladlam.melox.core.network

import org.junit.Assert.*
import org.junit.Test

class CloudUploadOriginTest {
    @Test fun onlyTheProviderHttpsUploadOriginMayReceiveAudioAndItsToken() {
        assertEquals("https://nosup-hz1.127.net/", cloudUploadOrigin("https://nosup-hz1.127.net"))
        for (value in listOf("http://nosup-hz1.127.net", "https://nosup-hz1.127.net.evil.test", "https://foo.127.net",
            "https://nosup.127.net:8443", "https://account@nosup.127.net", "https://nosup.127.net/path")) {
            assertNull(cloudUploadOrigin(value))
        }
    }
}
