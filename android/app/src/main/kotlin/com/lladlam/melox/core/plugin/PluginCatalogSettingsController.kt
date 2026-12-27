package com.lladlam.melox.core.plugin

import android.content.Context
import android.os.Process
import android.os.UserManager
import com.lladlam.melox.core.music.model.SourceId

/** Native settings commands. All disk/package-manager work runs on its caller's IO dispatcher.
 * Entries from a picker, shelf or restored Compose state cannot supply the trust pins. */
internal class PluginCatalogSettingsController(private val manager:PluginManager,private val shelf:PluginRetainedCatalog,
    private val owner:CatalogOwner,private val directory:PluginCatalogDirectory) {
    class Selection internal constructor(val inspection:PluginCatalogDirectory.Inspection,internal val bytes:ByteArray?,
        internal val handle:PluginCatalogSessionInstall?,internal val expected:PluginManager.State?=null) {
        val enabled get()=expected?.status==PluginManager.Status.Enabled
        val canSave get()=bytes!=null && handle!=null && !enabled
        val staged get()=handle!=null
    }
    fun inspect(bytes:ByteArray):Selection {
        val frozen=bytes.copyOf();return Selection(directory.inspect(frozen),frozen,null)
    }
    fun confirmPublicReceipt(original:Selection, receipt:OwnerCatalogReceipt):Selection {
        require(owner.current() && original.handle==null && original.bytes!=null && receipt.inspection.ready)
        require(original.inspection.review.candidate.archiveSha256==receipt.inspection.review.candidate.archiveSha256)
        // No persistent trust anchor: never retain this manual approval or offer shelf recovery for it.
        synchronized(manualReviews){manualReviews[receipt.inspection.review]=java.lang.ref.WeakReference(receipt.inspection)}
        return Selection(receipt.inspection,null,null)
    }
    private fun state(h:PluginCatalogSessionInstall):PluginManager.State {
        val st=requireNotNull(manager.plugins.value[h.review.candidate.manifest.sourceId])
        require(manager.reviewedSession(st,owner)===h);return st
    }
    private fun bound(ins:PluginCatalogDirectory.Inspection) = CatalogOwner(owner.fingerprint) { owner.current() && ins.ready }
    fun stage(s:Selection):Selection {
        require(s.handle==null && s.inspection.ready)
        val handle=manager.stageReviewedCatalog(s.inspection.review,bound(s.inspection))
        return Selection(s.inspection,s.bytes,handle,state(handle))
    }
    fun current(expected:PluginManager.State):Selection? {
        val h=manager.reviewedSession(expected,owner)?:return null
        val inspection=synchronized(manualReviews){manualReviews[h.review]?.get()}?:directory.existing(h.review)
        return Selection(inspection,null,h,expected)
    }
    fun enable(s:Selection):Selection {
        val h=requireNotNull(s.handle);val ins=s.inspection;val r=ins.review
        require(!s.enabled && h.review===r && ins.ready && owner.current())
        manager.enableReviewedCatalog(h,r.candidate.archiveSha256,requireNotNull(r.expectedPublisher),r.requested)
        return Selection(ins,null,h,state(h))
    }
    /** Restricted to the owner-confirmed public GET receipt path. No arbitrary invocation surface,
     * persistent setting, alternate/native provider, account, local IO, or write method. */
    fun diagnosticEntry(s:Selection):String? {
        if(!s.enabled || !s.inspection.ready || s.handle==null) return null
        val manual=synchronized(manualReviews){manualReviews[s.handle.review]?.get()}
        return if(manual!==s.inspection)null else StandaloneReadDiagnostic.entry(s.inspection.review.requested.grants)
    }
    suspend fun diagnose(s:Selection,input:String):String {
        val entry=requireNotNull(diagnosticEntry(s))
        val text=StandaloneReadDiagnostic.input(input)
        val h=requireNotNull(s.handle);val expected=requireNotNull(s.expected)
        val p=requireNotNull(manager.standaloneProvider(expected,owner,h))
        fun current()=manager.standaloneProvider(expected,owner,h)===p
        val n=when(entry) {
            "search"->p.searchSongs(text,1,5,::current).items.size
            "lyrics"->p.lyrics(com.lladlam.melox.core.music.model.MusicTrack(
                com.lladlam.melox.core.music.model.MusicResourceId(p.sourceId,text),text,emptyList()),::current).lines.size
            else->error("UNSUPPORTED_OPERATION")
        }
        check(current())
        return if(entry=="search")"该插件返回 ${n} 首；未调用原生音源。" else "该插件返回 ${n} 行歌词；未调用原生音源。"
    }
    fun revoke(s:Selection) {
        require(owner.current());s.handle?.let { require(it.ownerFingerprint==owner.fingerprint && state(it)===s.expected);manager.revokeReviewedCatalog(it) }
    }
    fun retain(s:Selection) {
        val h=requireNotNull(s.handle);val ins=s.inspection;val r=ins.review
        require(s.canSave && h.review===r && ins.ready)
        manager.retainReviewedCatalog(shelf,bound(ins),h,requireNotNull(s.bytes),r.candidate.archiveSha256,
            requireNotNull(r.expectedPublisher),r.requested,PluginRetainedCatalog.MAX_AGE)
    }
    fun saved()=shelf.sources(owner)
    fun forget(source:SourceId)=manager.forgetReviewedCatalog(shelf,owner,source)
    fun reopen(source:SourceId):Selection {
        // Keep the independently evaluated live pin inside the restored lease as well as the
        // shelf's owner/time/generation checks. A withdrawn policy cannot authorize a later call.
        val accepted=java.util.concurrent.atomic.AtomicReference<PluginCatalogDirectory.Inspection?>()
        val boundOwner=CatalogOwner(owner.fingerprint){ owner.current() && accepted.get()?.ready!=false }
        val handle=manager.reopenReviewedCatalog(shelf,boundOwner,source) { bytes ->
            directory.inspect(bytes).also { require(it.ready);accepted.set(it) }.review
        }
        val inspection=requireNotNull(accepted.get());require(handle.review===inspection.review)
        return Selection(inspection,null,handle,state(handle))
    }
    companion object {
        // Process only; the staged lease holds its own live pin. Never promote an archive match
        // to trust or reuse another review object, profile or manager session.
        private val manualReviews=java.util.WeakHashMap<PluginCatalogReview,java.lang.ref.WeakReference<PluginCatalogDirectory.Inspection>>()
        /** Even if the OS profile or its shelf cannot be opened, allow inert inspection only. */
        fun previewOnly(bytes:ByteArray)=Selection(PluginCatalogDirectory.shipping.inspect(bytes),null,null)
        fun forApp(context:Context,manager:PluginManager):PluginCatalogSettingsController {
            val app=context.applicationContext;val uid=Process.myUid()
            val serial=requireNotNull(app.getSystemService(UserManager::class.java)).getSerialNumberForUser(Process.myUserHandle())
            require(serial>=0)
            @Suppress("DEPRECATION")
            val installed=app.packageManager.getPackageInfo(app.packageName,0).firstInstallTime
            require(installed>0)
            // App installation within this Android user/profile, not a music-service account or device identifier.
            val key=PluginPackageTrust.sha256("melox-catalog-owner:1|${app.packageName}|$uid|$serial|$installed".toByteArray(Charsets.UTF_8))
            return PluginCatalogSettingsController(manager,PluginRetainedCatalog.forApp(app),CatalogOwner(key){Process.myUid()==uid},
                PluginCatalogDirectory.shipping)
        }
    }
}
