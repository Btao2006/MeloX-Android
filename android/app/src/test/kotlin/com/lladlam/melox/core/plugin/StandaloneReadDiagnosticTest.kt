package com.lladlam.melox.core.plugin

import org.junit.Assert.*
import org.junit.Test

class StandaloneReadDiagnosticTest {
    private val one=CatalogScope("plugin:org.example.demo","0".repeat(64),"lyrics","lyrics","guest.lyrics",1,"anonymous","a".repeat(64))
    @Test fun permitsOnlySinglePublicReadWithMatchingOperationEntryAndCapability() {
        assertEquals("lyrics",StandaloneReadDiagnostic.entry(setOf(one)))
        assertEquals("search",StandaloneReadDiagnostic.entry(setOf(one.copy(entry="search",capability="search"))))
        assertNull(StandaloneReadDiagnostic.entry(emptySet()))
        for(s in listOf(one.copy(capability="search"),one.copy(entry="resolvePlayback"),one.copy(entry="setFavorite"),
            one.copy(identityPolicy="localIndexRead"),one.copy(identityPolicy="linked"),one.copy(descriptorSha256=null))){
            assertNull(StandaloneReadDiagnostic.entry(setOf(s)))
        }
        assertNull(StandaloneReadDiagnostic.entry(setOf(one,one.copy(operation="guest.other"))))
    }
    @Test fun boundsInputBeforeInvocation() {
        assertEquals("示例",StandaloneReadDiagnostic.input(" 示例 "))
        for(x in listOf(" ","a".repeat(129),"x\u0000y","x\ny"))
            assertThrows(IllegalArgumentException::class.java){StandaloneReadDiagnostic.input(x)}
    }
}
