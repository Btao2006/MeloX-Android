package com.lladlam.melox.core.plugin

/** Process-local installation. Review metadata and package bytes confer no authority by themselves.
 * No bearer token, current account or grant is serialized; the host supplies the owner-generation check. */
internal class PluginCatalogSessionInstall(
    val review: PluginCatalogReview,
    private val ownerCurrent: () -> Boolean,
    private val now: () -> Long,
    private val started: Long = now(),
    val ownerFingerprint:String? = null,
) {
    private val revoked = java.util.concurrent.atomic.AtomicBoolean(false)
    private val enabled = java.util.concurrent.atomic.AtomicBoolean(false)
    fun current(): Boolean {
        if (revoked.get()) return false
        val valid=runCatching { val elapsed=now()-started; elapsed in 0L until 30*60_000L && ownerCurrent() }.getOrDefault(false)
        if (!valid) revoke()
        return valid && !revoked.get()
    }
    fun revoke() { revoked.set(true) }
    fun approve(archive: String, publisher: String, selected: CatalogApproval): PluginCatalogAdmission {
        check(current())
        val consent = review.confirm(archive,publisher,selected)
        check(enabled.compareAndSet(false,true)) { "explicit consent already used" }
        consent.claimTrial(review.candidate)
        check(current())
        return consent
    }
}
