package com.lladlam.melox.core.network

import com.lladlam.melox.core.plugin.PluginWireContract
import com.lladlam.melox.core.provider.netease.LegacyNeteaseMessageRead
import com.lladlam.melox.core.provider.netease.LegacyNeteaseMutation
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PrivateMessageReadPlanTest {
    @Test fun hostOwnsPathAndPeerAndNeverDelegatesAccountCredentials() {
        val peer = 9007199254740993L
        val spec = LegacyNeteaseMessageRead.history(peer, 999)
        assertEquals("/api/msg/private/history", spec.path)
        assertEquals(peer.toString(), spec.input.getString("peer"))
        assertEquals(200, spec.input.getInt("limit"))
        val payload = JSONObject(spec.payload.toString()).put("userId", peer.toString())
        val plan = JSONObject().put("operation", "history").put("payload", payload.toString())
        PluginWireContract.check("privateMessageRead", plan.toString())
        assertEquals(peer, LegacyNeteaseMutation.validate(plan, spec.operation, spec.payload).getLong("userId"))
        val replacement = JSONObject(payload.toString()).put("userId", "7")
        assertTrue(runCatching { LegacyNeteaseMutation.validate(plan.put("payload", replacement.toString()), spec.operation, spec.payload) }.isFailure)
        assertTrue(runCatching { PluginWireContract.check("privateMessageRead", plan.put("url", "https://example.test").toString()) }.isFailure)
        assertFalse(LegacyNeteaseMessageRead.contacts(peer, 10).input.has("peer"))
    }
}
