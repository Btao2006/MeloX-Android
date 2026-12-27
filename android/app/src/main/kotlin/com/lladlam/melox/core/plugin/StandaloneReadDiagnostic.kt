package com.lladlam.melox.core.plugin

/** An owner-facing test of a single already-authorized source, not a global compatibility switch. */
internal object StandaloneReadDiagnostic {
    fun entry(scopes:Set<CatalogScope>):String? {
        val s=scopes.singleOrNull()?:return null
        if(s.identityPolicy!="anonymous" || s.descriptorSha256==null)return null
        return s.entry.takeIf { (it=="search" && s.capability=="search") || (it=="lyrics" && s.capability=="lyrics") }
    }
    fun input(raw:String)=raw.trim().also { require(it.length in 1..128 && it.none(Char::isISOControl)) }
}
