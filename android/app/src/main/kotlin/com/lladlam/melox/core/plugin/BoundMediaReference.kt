package com.lladlam.melox.core.plugin

import org.json.JSONObject

/** References select only the exact host-owned request. No paths, URLs, headers, account IDs or claimed rights. */
internal object BoundMediaReference {
    fun requireLegacy(reference: JSONObject, requestedId: String, method: String) {
        require(method == "resolvePlayback" || method == "resolveDownload") { "PERMISSION_DENIED" }
        require(reference.length() == 2 && reference.opt("type") == "nativeAccountMedia" &&
            reference.opt("id") == requestedId) { "PERMISSION_DENIED" }
    }
}
