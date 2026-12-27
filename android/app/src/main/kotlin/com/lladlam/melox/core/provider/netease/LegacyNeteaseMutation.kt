package com.lladlam.melox.core.provider.netease

import com.lladlam.melox.core.plugin.PluginJson
import org.json.JSONObject

/** No URL, cookie, signing input or caller-controlled operation is accepted from a worker. */
internal class LegacyNeteaseMutation(val payload: JSONObject, val current: () -> Boolean) {
    companion object {
        fun validate(plan: JSONObject, operation: String, expected: JSONObject): JSONObject {
            require(plan.length() == 2 && plan.get("operation") == operation)
            val raw = plan.get("payload") as String
            PluginJson.check(raw, 4096)
            val data = JSONObject(raw)
            require(data.length() == expected.length())
            val normalized = JSONObject()
            expected.keys().forEach { field ->
                val target = expected.get(field)
                val value = data.get(field)
                // Long resource IDs cross the JS boundary as opaque strings, never rounded doubles.
                if (target is Long) {
                    require(target > 0 && value == target.toString())
                    normalized.put(field, target)
                } else {
                    require(value == target)
                    normalized.put(field, value)
                }
            }
            return normalized
        }
    }
}
