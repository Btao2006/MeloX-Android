package com.lladlam.melox.core.plugin

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class BoundMediaReferenceTest {
    @Test fun exactLegacyReferenceKeepsItsOriginalWireShape() {
        val v=JSONObject().put("id","a").put("type","nativeAccountMedia")
        BoundMediaReference.requireLegacy(v,"a","resolvePlayback")
        BoundMediaReference.requireLegacy(v,"a","resolveDownload")
        for((id,method) in listOf("b" to "resolvePlayback","a" to "resolveFallback"))
            assertTrue(runCatching { BoundMediaReference.requireLegacy(v,id,method) }.isFailure)
        assertTrue(runCatching { BoundMediaReference.requireLegacy(v.put("url","unexpected"),"a","resolvePlayback") }.isFailure)
    }
}
