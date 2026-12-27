package com.lladlam.melox.core.remoteconfig

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MeloXRemoteConfigVerifierTest {
    @Test
    fun verifiesPublishedVersionTwoEnvelopeWithPinnedProductionKey() {
        val verified = MeloXRemoteConfigVerifier().verify(fixture())

        assertEquals(MeloXRemoteConfigVerifier.KeyId, verified.keyId)
        assertEquals(11, verified.config.configVersion)
        assertEquals(listOf("12-25", "01-01"), verified.config.seasonalCovers.map { it.start })
        assertTrue(verified.config.appliesTo(11))
        assertTrue(verified.config.appliesTo(28))
        assertEquals("qq_music", verified.config.fallback.order.first())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMutatedPublishedPayload() {
        val envelope = JSONObject(fixture())
        val payload = envelope.getString("payload")
        envelope.put("payload", payload.dropLast(1) + if (payload.last() == 'A') "B" else "A")

        MeloXRemoteConfigVerifier().verify(envelope.toString())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownSigningKey() {
        val envelope = JSONObject(fixture()).put("keyId", "unknown-key")

        MeloXRemoteConfigVerifier().verify(envelope.toString())
    }

    private fun fixture(): String = checkNotNull(
        javaClass.classLoader?.getResourceAsStream("remote-config-v2-envelope.json"),
    ).bufferedReader().use { it.readText() }
}
