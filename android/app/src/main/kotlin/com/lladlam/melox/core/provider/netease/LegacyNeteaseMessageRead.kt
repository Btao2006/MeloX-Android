package com.lladlam.melox.core.provider.netease

import org.json.JSONObject

/** Only call-site intent crosses IPC. The native caller owns the URL, account and response parser. */
internal class LegacyNeteaseMessageRead private constructor(
    val operation: String,
    val path: String,
    val input: JSONObject,
    val payload: JSONObject,
) {
    companion object {
        private fun input(action: String, limit: Int) = JSONObject().put("action", action).put("limit", limit)

        fun contacts(owner: Long, limit: Int): LegacyNeteaseMessageRead {
            require(owner > 0)
            val size = limit.coerceIn(1, 1_000)
            return LegacyNeteaseMessageRead("contacts", "/api/user/getfollows/$owner", input("contacts", size),
                JSONObject().put("offset", 0).put("limit", size).put("order", true))
        }

        fun conversations(limit: Int): LegacyNeteaseMessageRead {
            val size = limit.coerceIn(1, 100)
            return LegacyNeteaseMessageRead("conversations", "/api/msg/private/users", input("conversations", size),
                JSONObject().put("offset", 0).put("limit", size).put("total", "true"))
        }

        fun history(peer: Long, limit: Int): LegacyNeteaseMessageRead {
            require(peer > 0)
            val size = limit.coerceIn(1, 200)
            return LegacyNeteaseMessageRead("history", "/api/msg/private/history", input("history", size).put("peer", peer.toString()),
                JSONObject().put("userId", peer).put("limit", size).put("time", -1).put("total", "true"))
        }
    }
}
