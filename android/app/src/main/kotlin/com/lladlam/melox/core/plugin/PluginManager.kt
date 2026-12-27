package com.lladlam.melox.core.plugin

import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.provider.MusicProvider
import com.lladlam.melox.core.music.provider.MusicProviderRegistry
import java.io.Closeable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Lifecycle owner. All calls perform disk/runtime work and must run off the main thread. */
class PluginManager(
    private val store: PluginRepository,
    private val registry: MusicProviderRegistry,
    private val factory: ProviderFactory,
    private val readPersistentDiagnostics: (SourceId) -> List<String> = { emptyList() },
    private val erasePersistentDiagnostics: (SourceId) -> Unit = {},
) : Closeable {
    fun interface ProviderFactory {
        /** Must fully load/check the entry and declared capabilities before returning. */
        fun prepare(plugin: PluginArchiveReader.Package): LoadedProvider
    }

    data class LoadedProvider(val provider: MusicProvider, val resources: Closeable)
    enum class Status { Disabled, Enabled, Failed }
    data class State(val manifest: PluginManifest, val status: Status, val error: String? = null,
        val publisher: PluginPackageTrust.Publisher? = null, val archiveSha256: String = "", val integrityChecked: Boolean = false, internal val revision: Long = 0)

    private val lock = Any()
    private val trialEpoch = java.util.concurrent.atomic.AtomicLong()
    private val trials = mutableSetOf<PluginRuntime>()
    private data class ReviewedSlot(val install: PluginCatalogSessionInstall, var resource: LoadedProvider? = null,
        var expiry: java.util.concurrent.ScheduledFuture<*>? = null)
    private val reviewedSessions = mutableMapOf<SourceId, ReviewedSlot>()
    private val expiryExecutor by lazy {
        java.util.concurrent.ScheduledThreadPoolExecutor(1) { work -> Thread(work,"melox-reviewed-expiry").apply { isDaemon=true } }.apply {
            setRemoveOnCancelPolicy(true)
            setKeepAliveTime(5,java.util.concurrent.TimeUnit.SECONDS)
            allowCoreThreadTimeOut(true)
        }
    }
    private fun withdrawReviewed(source: SourceId) {
        val slot = reviewedSessions.remove(source) ?: return
        slot.install.revoke()
        slot.expiry?.cancel(false)
        slot.resource?.let { registry.unregisterDynamic(source); runCatching { it.resources.close() } }
        state.value = state.value - source
    }
    /** Stage the already signed, independently reviewed package disabled. No V1 store change,
     * adapter construction, registry publication, implicit enable, or restart persistence. */
    internal fun stageReviewedCatalog(review: PluginCatalogReview, ownerCurrent: () -> Boolean): PluginCatalogSessionInstall =
        stageReviewedCatalog(review,null,ownerCurrent)
    internal fun stageReviewedCatalog(review: PluginCatalogReview, owner: CatalogOwner): PluginCatalogSessionInstall =
        stageReviewedCatalog(review,owner.fingerprint,owner.current)
    private fun stageReviewedCatalog(review: PluginCatalogReview, ownerFingerprint:String?,
        ownerCurrent: () -> Boolean): PluginCatalogSessionInstall = synchronized(lock) {
        checkOpen()
        val pkg=review.candidate
        val source=pkg.manifest.sourceId
        require(review.readyForExplicitReview && review.requested.grants.isNotEmpty())
        require(source !in loaded && store.read(source)==null && store.installed().none { it.sourceId == null || it.sourceId == source })
        require(source in reviewedSessions || source !in state.value)
        val receipt=PluginCatalogSessionInstall(review,ownerCurrent,{ System.nanoTime()/1_000_000L },ownerFingerprint=ownerFingerprint)
        check(receipt.current())
        withdrawReviewed(source)
        val slot=ReviewedSlot(receipt)
        reviewedSessions[source]=slot
        slot.expiry=expiryExecutor.scheduleWithFixedDelay({
            if(!receipt.current()) synchronized(lock) {
                if(reviewedSessions[source]===slot) withdrawReviewed(source)
            }
        },1,1,java.util.concurrent.TimeUnit.SECONDS)
        state.value=state.value+(source to State(pkg.manifest,Status.Disabled,publisher=pkg.publisher,
            archiveSha256=pkg.archiveSha256,integrityChecked=pkg.integrityChecked,revision=++revision))
        receipt
    }
    /** Separate explicit action: publish only the read-only provider after checking every requested tuple.
     * Never stores an enabled-source flag or selects this source for playback. */
    internal fun enableReviewedCatalog(install: PluginCatalogSessionInstall, archive: String,
        publisher: String, selected: CatalogApproval): State = synchronized(lock) {
        checkOpen()
        val pkg=install.review.candidate; val source=pkg.manifest.sourceId
        val slot=requireNotNull(reviewedSessions[source]); check(slot.install===install && slot.resource==null)
        val consent=install.approve(archive,publisher,selected)
        val prepared=try { factory.prepare(pkg) } catch (failure:Throwable) { withdrawReviewed(source);throw failure }
        var registered=false
        try {
            val runtime=prepared.resources
            require(prepared.provider.sourceId==source && runtime is PluginRuntime)
            val next=State(pkg.manifest,Status.Enabled,publisher=pkg.publisher,archiveSha256=pkg.archiveSha256,
                integrityChecked=pkg.integrityChecked,revision=++revision)
            runtime.publishInstallation(pkg.archiveSha256,consent) { state.value[source]===next && install.current() }
            check(install.current())
            registry.registerDynamic(prepared.provider,enabled=false);registered=true
            slot.resource=prepared
            state.value=state.value+(source to next)
            check(install.current() && registry.setDynamicEnabled(source,true))
            next
        } catch (failure:Throwable) {
            if(registered) registry.unregisterDynamic(source)
            slot.resource=null; withdrawReviewed(source);runCatching { prepared.resources.close() };throw failure
        }
    }
    /** Exposes only the current OS owner's exact session to its settings screen. */
    internal fun reviewedSession(expected:State,owner:CatalogOwner):PluginCatalogSessionInstall? = synchronized(lock) {
        val id=expected.manifest.sourceId
        if(state.value[id]!==expected || !owner.current())null else reviewedSessions[id]?.install?.takeIf {
            it.ownerFingerprint==owner.fingerprint && it.current()
        }
    }
    /** Diagnostic lookup only. Never asks for a built-in source or constructs a provider. */
    internal fun standaloneProvider(expected:State, owner:CatalogOwner, install:PluginCatalogSessionInstall):PluginMusicProvider? = synchronized(lock) {
        val id=expected.manifest.sourceId
        if(id.builtIn!=null || expected.manifest.apiVersion!=2 || expected.status!=Status.Enabled ||
            reviewedSession(expected,owner)!==install) return@synchronized null
        val provider=reviewedSessions[id]?.resource?.provider as? PluginMusicProvider ?: return@synchronized null
        provider.takeIf { registry[id]===it && it.sourceId==id && it.archiveDigest==expected.archiveSha256 &&
            it.manifest===expected.manifest && install.current() }
    }
    internal fun revokeReviewedCatalog(install: PluginCatalogSessionInstall) = synchronized(lock) {
        val id=install.review.candidate.manifest.sourceId
        if(reviewedSessions[id]?.install===install) withdrawReviewed(id)
    }
    /** A third, distinct native user action: keep a disabled package for a limited time.
     * Neither an enabled session nor a caller without the exact staged owner may persist it. */
    internal fun retainReviewedCatalog(store:PluginRetainedCatalog, owner:CatalogOwner, install:PluginCatalogSessionInstall,
        archive:ByteArray, confirmedArchive:String, confirmedPublisher:String, selected:CatalogApproval,
        retentionMillis:Long) = synchronized(lock) {
        checkOpen()
        val source=install.review.candidate.manifest.sourceId
        val slot=requireNotNull(reviewedSessions[source])
        require(slot.install===install && slot.resource==null && install.ownerFingerprint==owner.fingerprint)
        val bound=CatalogOwner(owner.fingerprint){install.current() && owner.current()}
        store.retain(bound,archive,install.review,confirmedArchive,confirmedPublisher,selected,retentionMillis)
        withdrawReviewed(source)
    }
    /** Never called by startup restore. Even a fully revalidated shelf record returns a fresh DISABLED
     * instance. Only a separate enableReviewedCatalog action may publish it. */
    internal fun reopenReviewedCatalog(store:PluginRetainedCatalog,owner:CatalogOwner,source:SourceId,
        reviewer:(ByteArray)->PluginCatalogReview):PluginCatalogSessionInstall = synchronized(lock) {
        checkOpen()
        val saved=store.reopen(owner,source.value,reviewer)
        stageReviewedCatalog(saved.review,CatalogOwner(owner.fingerprint,saved.current))
    }
    internal fun forgetReviewedCatalog(store:PluginRetainedCatalog,owner:CatalogOwner,source:SourceId) = synchronized(lock) {
        checkOpen();check(owner.current())
        if(reviewedSessions[source]?.install?.ownerFingerprint==owner.fingerprint) withdrawReviewed(source)
        store.forget(owner,source.value)
    }
    private fun revokeTrials() {
        reviewedSessions.keys.toList().forEach(::withdrawReviewed)
        trialEpoch.incrementAndGet()
        trials.forEach { runCatching { it.close() } }
        trials.clear()
    }

    /** Nonpersistent acceptance entry. No provider registration, package-store mutation, default selection
     * or account action. A verified, separately pinned publisher and one-use explicit scope consent are
     * required; the release importer does not call this. Lifecycle changes invalidate pending trials. */
    internal suspend fun evaluateCatalogRead(review: PluginCatalogReview, consent: PluginCatalogAdmission,
        capability: PluginCapability, method: String, args: org.json.JSONArray): String {
        val pkg = review.candidate
        val epoch = synchronized(lock) {
            checkOpen()
            require(pkg.manifest.catalogReads.any { it.capability == capability && it.entry == method })
            consent.claimTrial(pkg)
            trialEpoch.get()
        }
        fun current() = trialEpoch.get() == epoch
        val frozen = args.toString().also { PluginJson.check(it) }
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val prepared = factory.prepare(pkg)
            prepared.resources.use { resource ->
                require(prepared.provider.sourceId == pkg.manifest.sourceId && resource is PluginRuntime)
                synchronized(lock) {
                    checkOpen(); check(current()) { "CANCELLED" }
                    resource.publishInstallation(pkg.archiveSha256, consent, ::current)
                    trials.add(resource)
                }
                try {
                    resource.invokeGuarded(method, org.json.JSONArray(frozen), ::current, capability = capability).also {
                        PluginWireContract.check(method, it); check(current()) { "CANCELLED" }
                    }
                } finally { synchronized(lock) { trials.remove(resource) } }
            }
        }
    }
    /** Captured before a signed trial is presented; late confirmation cannot survive lifecycle changes. */
    internal fun prepareMutationPrompt(archive:ByteArray, expectedPublisher:String, policy:CatalogScope,
        port:PluginScopedMutation.Port, publicAccountAlias:String, accountLabel:String, id:String, favorite:Boolean):PluginMutationPrompt =
        PluginMutationPrompt.prepare(mutationTrialLifetime(), { action -> PluginRuntime.withWorkerGate(action) },
            archive,expectedPublisher,policy,port,publicAccountAlias,accountLabel,id,favorite)
    private fun mutationTrialLifetime(): ()->Boolean {
        val epoch=synchronized(lock){checkOpen();trialEpoch.get()}
        return {trialEpoch.get()==epoch}
    }
    /** Explicit nonpersistent rehearsal, never selected by installed V1 providers or restored on boot. */
    internal fun prepareLocalMutationPrompt(context:android.content.Context, archive:ByteArray, publisher:String,
        reviewed:CatalogScope, installationRevision:String, ownerRevision:String, original:org.json.JSONArray,
        ownerActionCurrent:()->Boolean):LocalMutationConsent {
        check(android.os.Looper.myLooper()!=android.os.Looper.getMainLooper())
        val lifetime=mutationTrialLifetime()
        val signed=SignedLocalMutation.inspect(archive,publisher,reviewed)
        val action=SignedLocalMutation.Action.capture(reviewed,installationRevision,ownerRevision,original) {
            lifetime() && ownerActionCurrent()
        }
        return LocalMutationConsent.prepare(context,signed,action) { work->PluginRuntime.withWorkerGate(work) }
    }

    private var revision = 0L
    private val loaded = mutableMapOf<SourceId, LoadedProvider>()
    private val state = MutableStateFlow<Map<SourceId, State>>(emptyMap())
    val plugins = state.asStateFlow()
    private val damaged = MutableStateFlow<List<PluginPackageStore.Installed>>(emptyList())
    val damagedPackages = damaged.asStateFlow()
    private val recoveryIssue = MutableStateFlow<String?>(null)
    val recoveryError = recoveryIssue.asStateFlow()
    fun resetEnabledState() = synchronized(lock) {
        checkOpen()
        revokeTrials()
        store.setEnabledSources(emptySet())
        loaded.forEach { (source, item) -> registry.unregisterDynamic(source); runCatching { item.resources.close() } }
        loaded.clear()
        recoveryIssue.value = null
        restore()
    }
    internal suspend fun invokeUi(expected: State, method: String, request: org.json.JSONObject): org.json.JSONObject {
        val source = expected.manifest.sourceId
        val target = synchronized(lock) {
            check(state.value[source] === expected && expected.status == Status.Enabled)
            require(PluginCapability.UserInterface in expected.manifest.capabilities)
            require(method in PluginCapability.UserInterface.methods)
            loaded.getValue(source)
        }
        val runtime = target.resources as PluginInvoker
        val raw = runtime.invoke(method, org.json.JSONArray().put(request))
        PluginWireContract.check(method, raw)
        synchronized(lock) { check(loaded[source] === target && state.value[source] === expected) }
        if ((runtime as? PluginRuntime)?.consumeAccountRefresh() == true) {
            accountChanged(source)
        }
        return org.json.JSONObject(raw)
    }

    fun publisherFingerprint(source: SourceId): String? = synchronized(lock) { store.publisherFingerprint(source) }
    fun dismissDamaged(storageKey: String) = synchronized(lock) {
        store.dismissDamaged(storageKey)
        damaged.value = damaged.value.filterNot { it.storageKey == storageKey }
    }
    fun diagnostics(source: SourceId): List<String> = synchronized(lock) {
        val entry = state.value[source] ?: return@synchronized listOf("插件未安装：${source.value}")
        buildList {
            add("${source.value} · ${entry.manifest.version} · API ${entry.manifest.apiVersion} · ${entry.status}")
            entry.error?.let { add("宿主错误：$it · ${PluginErrors.message(it)}") }
            runCatching { readPersistentDiagnostics(source) }.fold(
                onSuccess = { addAll(it) }, onFailure = { add("持久诊断无法读取，原文件已保留，可清除后重试") })
            val runtime = loaded[source]?.resources as? PluginRuntime
            runtime?.logs()?.takeLast(30)?.forEach { add("${it.level}: ${it.message}") }
            if (runtime == null) add("运行时未加载")
        }
    }
    fun clearDiagnostics(source: SourceId) = synchronized(lock) {
        checkOpen()
        erasePersistentDiagnostics(source)
        (loaded[source]?.resources as? PluginRuntime)?.clearLogs()
    }
    private var closed = false

    /** Interactive installs only. Restores and updates retain the user's enabled state. */
    fun installFromUi(archive: ByteArray, approvedPublisherArchive: String? = null) = synchronized(lock) {
        val manifest = install(archive, approvedPublisherArchive)
        if (manifest.isMusicSource) enable(manifest.sourceId)
        manifest
    }

    fun install(archive: ByteArray, approvedPublisherArchive: String? = null): PluginManifest = synchronized(lock) {
        checkOpen()
        revokeTrials()
        val candidate = PluginArchiveReader.read(archive)
        require(store.read(candidate.manifest.sourceId) == null) { "plugin already installed" }
        val remembered = store.publisherFingerprint(candidate.manifest.sourceId)
        require(remembered == null || remembered == (candidate.publisher?.fingerprint ?: PluginPackageTrust.UNSIGNED) || approvedPublisherArchive == candidate.archiveSha256) {
            "PUBLISHER_CHANGE_APPROVAL_REQUIRED"
        }
        store.setEnabledSources(store.enabledSources() - candidate.manifest.sourceId)
        val manifest = store.install(archive)
        publish(State(manifest, Status.Disabled))
        manifest
    }

    fun restore(): List<PluginPackageStore.Installed> = synchronized(lock) {
        checkOpen()
        revokeTrials()
        val installed = store.installed()
        damaged.value = installed.filter { it.manifest == null }
        val desired = try { store.enabledSources() } catch (error: Exception) {
            recoveryIssue.value = "插件启用状态无法读取：${error.javaClass.simpleName}。包和用户数据已保留，可重置为全部禁用。"
            emptySet()
        }
        installed.forEach { item ->
            val manifest = item.manifest ?: return@forEach
            if (manifest.sourceId !in loaded) {
                publish(State(manifest, Status.Disabled))
                if (manifest.sourceId in desired) {
                    try { enable(manifest.sourceId) }
                    catch (error: Exception) { publish(State(manifest, Status.Failed, PluginErrors.code(error))) }
                }
            }
        }
        installed
    }

    fun enable(source: SourceId) = synchronized(lock) {
        checkOpen()
        revokeTrials()
        if (source in loaded) return@synchronized
        val plugin = store.read(source) ?: error("plugin is not installed")
        val pinned = store.publisherFingerprint(source)
        require(pinned == null || pinned == (plugin.publisher?.fingerprint ?: PluginPackageTrust.UNSIGNED)) { "PUBLISHER_RECORD_MISMATCH" }
        val candidate = try { factory.prepare(plugin) }
        catch (error: Exception) {
            publish(State(plugin.manifest, Status.Failed, PluginErrors.code(error)))
            throw error
        }
        try {
            require(candidate.provider.sourceId == source) { "provider identity mismatch" }
            val next = preparePublication(plugin, candidate)
            registry.registerDynamic(candidate.provider, enabled = false)
            try {
                store.setEnabledSources(store.enabledSources() + source)
            } catch (error: Throwable) {
                registry.unregisterDynamic(source)
                throw error
            }
            loaded[source] = candidate
            registry.setDynamicEnabled(source, true)
            state.value = state.value + (source to next)
        } catch (error: Throwable) {
            runCatching { candidate.resources.close() }
            publish(State(plugin.manifest, Status.Failed, PluginErrors.code(error)))
            throw error
        }
    }

    fun disable(source: SourceId) = synchronized(lock) {
        checkOpen()
        revokeTrials()
        PluginOAuth.cancel(source)
        // A failed durable state write leaves the running provider unchanged.
        store.setEnabledSources(store.enabledSources() - source)
        registry.unregisterDynamic(source)
        loaded.remove(source)?.let { runCatching { it.resources.close() } }
        state.value[source]?.let { publish(it.copy(status = Status.Disabled, error = null)) }
    }

    fun update(source: SourceId, archive: ByteArray, approvedManifest: PluginManifest? = null, approvedPublisherArchive: String? = null): PluginManifest = synchronized(lock) {
        checkOpen()
        revokeTrials()
        PluginOAuth.cancel(source)
        val previous = loaded[source]
        var candidate: LoadedProvider? = null
        var next: State? = null
        try {
            val manifest = store.update(source, archive) { plugin ->
                val priorPackage = store.read(source) ?: error("plugin is not installed")
                PluginPackageTrust.requireUpdate(priorPackage, plugin, approvedPublisherArchive)
                val prior = priorPackage.manifest
                require(!PluginPermissions.expands(prior, plugin.manifest) || approvedManifest == plugin.manifest) {
                    "PLUGIN_PERMISSION_APPROVAL_REQUIRED"
                }
                // Check even disabled upgrades so a broken entry does not replace the recoverable package.
                candidate = factory.prepare(plugin)
                require(candidate!!.provider.sourceId == source) { "provider identity mismatch" }
                val validation = com.lladlam.melox.core.music.provider.DynamicMusicProviders()
                validation.register(candidate!!.provider)
                if (previous != null) next = preparePublication(plugin, candidate!!)
            }
            if (previous != null) {
                registry.replaceDynamic(candidate!!.provider)
                loaded[source] = candidate!!
                state.value = state.value + (source to checkNotNull(next))
                candidate = null
                runCatching { previous.resources.close() }
            } else publish(State(manifest, Status.Disabled))
            manifest
        } finally {
            candidate?.let { runCatching { it.resources.close() } }
        }
    }

    fun uninstall(source: SourceId) = synchronized(lock) {
        disable(source)
        store.uninstall(source)
        state.value = state.value - source
        // Persistent diagnostics belong to the removed identity; otherwise an
        // uninstalled plugin leaves a file no UI entry can reach.
        runCatching { erasePersistentDiagnostics(source) }
    }

    /** Revoke in-flight requests and playback generation after an account change. */
    fun accountChanged(source: SourceId) = synchronized(lock) {
        checkOpen()
        revokeTrials()
        PluginOAuth.cancel(source)
        val old = loaded.remove(source) ?: return@synchronized
        registry.unregisterDynamic(source)
        runCatching { old.resources.close() }
        enable(source)
    }

    /** The browser launch and final account write must belong to the exact published installation. */
    internal fun withEnabledInstallation(expected: State, action: () -> Unit) = synchronized(lock) {
        val source = expected.manifest.sourceId
        checkOpen()
        check(expected.status == Status.Enabled && state.value[source] === expected && source in loaded) {
            "plugin installation changed"
        }
        action()
    }

    internal fun commitAccount(expected: State, action: () -> Unit) = withEnabledInstallation(expected) {
        replaceAccountContext(expected.manifest.sourceId, action)
    }

    internal fun commitAccount(source: SourceId, expected: PluginManifest, action: () -> Unit) = synchronized(lock) {
        checkOpen()
        check(state.value[source]?.manifest == expected && source in loaded) { "plugin changed during login" }
        replaceAccountContext(source, action)
    }

    internal fun commitReviewedAccount(expected: State, action: () -> Unit) = synchronized(lock) {
        val source = expected.manifest.sourceId
        checkOpen()
        check(expected.integrityChecked && expected.status == Status.Enabled && state.value[source] === expected && source in loaded) {
            "plugin changed during login"
        }
        replaceAccountContext(source, action)
    }

    /** Withdraw and close the old context BEFORE changing credentials/selection. No request may
     * acquire the next account's credentials through a still-registered previous Provider.
     */
    internal fun changeAccount(expected: State, action: () -> Unit) = synchronized(lock) {
        check(state.value[expected.manifest.sourceId] === expected) { "plugin installation changed" }
        changeAccount(expected.manifest.sourceId, expected.manifest, action)
    }

    internal fun changeAccount(source: SourceId, expected: PluginManifest, action: () -> Unit) = synchronized(lock) {
        checkOpen()
        check(state.value[source]?.manifest == expected) { "plugin changed during account operation" }
        PluginOAuth.cancel(source)
        replaceAccountContext(source, action)
    }

    private fun replaceAccountContext(source: SourceId, action: () -> Unit) {
        revokeTrials()
        val previous = loaded.remove(source)
        if (previous != null) {
            registry.unregisterDynamic(source)
            runCatching { previous.resources.close() }
        }
        var primary: Throwable? = null
        try { action() }
        catch (failure: Throwable) { primary = failure; throw failure }
        finally {
            if (previous != null) {
                try { enable(source) }
                catch (failure: Throwable) { primary?.addSuppressed(failure) ?: throw failure }
            }
        }
    }

    /** Process shutdown frees runtime resources without altering the desired enabled state. */
    override fun close() = synchronized(lock) {
        if (closed) return@synchronized
        closed = true
        revokeTrials()
        loaded.forEach { (source, item) ->
            registry.unregisterDynamic(source)
            runCatching { item.resources.close() }
        }
        loaded.clear()
        state.value = emptyMap()
    }

    /** Bind the candidate while it is still invisible. Failure cannot strand a registered closed runtime
     * or replace the recoverable archive; the exact object is made current only after the store commits. */
    private fun preparePublication(pkg: PluginArchiveReader.Package, target: LoadedProvider): State {
        val source = pkg.manifest.sourceId
        val next = State(pkg.manifest, Status.Enabled, publisher = pkg.publisher, archiveSha256 = pkg.archiveSha256,
            integrityChecked = pkg.integrityChecked, revision = ++revision)
        (target.resources as? PluginRuntime)?.publishInstallation(next.archiveSha256) { state.value[source] === next }
        return next
    }

    private fun publish(value: State) {
        check(value.status != Status.Enabled)
        val source = value.manifest.sourceId
        val installed = store.read(source)
        state.value = state.value + (source to value.copy(publisher = installed?.publisher,
            archiveSha256 = installed?.archiveSha256.orEmpty(), integrityChecked = installed?.integrityChecked == true, revision = ++revision))
    }
    private fun checkOpen() { check(!closed) { "plugin manager is closed" } }
}
