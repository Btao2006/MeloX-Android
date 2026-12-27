package com.lladlam.melox.core.provider.kugou

import java.security.MessageDigest
import java.security.SecureRandom

/** A reader-local comparison key, never a credential, preference or request parameter. */
internal class KugouSearchSessionStamp {
    private val salt = ByteArray(32).also(SecureRandom()::nextBytes)

    fun of(session: KugouSession): String = with(session) {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt)
        // Follow session equality; delimit fields before hashing to distinguish adjacent values.
        listOf(platform.name, token, userId.toString(), vipToken, vipType.toString(),
            dfid, mid, guid, dev, mac, webGl, auth, vipExpiresAtEpochSeconds.toString(),
            superVip.toString(), vipActive.toString(), freeListenEligible.toString()).forEach { value ->
            val bytes = value.toByteArray(Charsets.UTF_8)
            digest.update("${bytes.size}:".toByteArray(Charsets.US_ASCII))
            digest.update(bytes)
        }
        digest.digest().joinToString("") { it.toUByte().toString(16).padStart(2, '0') }
    }
}
