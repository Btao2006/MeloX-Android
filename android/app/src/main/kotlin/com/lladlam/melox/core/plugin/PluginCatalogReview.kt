package com.lladlam.melox.core.plugin

/** A review is inert. Neither displaying it nor remembering a prior V1 origin implies consent. */
internal class PluginCatalogReview private constructor(
    val candidate: PluginArchiveReader.Package, private val adapters: Map<CatalogScope,CatalogReadAdapter>,
    internal val expectedPublisher: String?,
) {
    val requested = CatalogApproval(candidate.manifest.catalogReads.map {
        it.bind(candidate.manifest.sourceId.value,candidate.archiveSha256)
    })
    val unknown: Set<CatalogScope> get() = requested.grants - adapters.keys
    val readyForExplicitReview: Boolean get() = unknown.isEmpty() && expectedPublisher != null && candidate.publisher?.fingerprint == expectedPublisher

    /** Confirmation must cover this exact archive and all and only the reviewed tuples.
     * No state is persisted by this transition. If any adapter is unavailable the old installation stays untouched. */
    fun confirm(confirmedArchive: String, confirmedPublisher: String, confirmed: CatalogApproval): PluginCatalogAdmission {
        return PluginCatalogAdmission.fromReview(this, confirmedArchive, confirmedPublisher, confirmed)
    }
    internal fun selectedAdapters() = requested.grants.map(adapters::getValue)
    companion object {
        /** Build adapter objects lazily only after a reviewer supplied an exact reviewed binary tuple.
         * Merely opening a SAF/network/account proposal must not initialize its underlying data source. */
        fun openRegistered(archive: ByteArray, registry: Collection<CatalogAdapterRegistration>,
            expectedPublisher: String? = null): PluginCatalogReview {
            val candidate = inspect(archive)
            val policies = registry.associate { it.scope to it.forPackage(candidate) }
            require(policies.size == registry.size)
            return verified(candidate, policies, expectedPublisher)
        }
        private fun inspect(archive: ByteArray): PluginArchiveReader.Package {
            require(archive.size in 1..4*1024*1024)
            return PluginArchiveReader.inspect(archive.copyOf())
        }
        fun open(archive: ByteArray, registry: Collection<CatalogReadAdapter>, expectedPublisher: String? = null): PluginCatalogReview {
            val candidate = inspect(archive)
            val policies = registry.associateBy { it.scope }
            require(policies.size == registry.size)
            return verified(candidate, policies, expectedPublisher)
        }
        private fun verified(candidate: PluginArchiveReader.Package, policies: Map<CatalogScope,CatalogReadAdapter>, expectedPublisher: String?): PluginCatalogReview {
            require(candidate.integrityChecked && candidate.manifest.apiVersion == 2 && candidate.archiveSha256.matches(Regex("[0-9a-f]{64}")))
            require(expectedPublisher == null || expectedPublisher.matches(Regex("[0-9a-f]{64}")))
            return PluginCatalogReview(candidate, policies, expectedPublisher)
        }
    }
}

/** A host-declared implementation, not a grant. No factory may derive a trusted digest from the candidate. */
internal class CatalogAdapterRegistration(val scope: CatalogScope,
    private val factory: (PluginManifest, CatalogScope) -> CatalogReadAdapter) {
    fun forPackage(pkg: PluginArchiveReader.Package): CatalogReadAdapter = object : CatalogReadAdapter {
        override val scope = this@CatalogAdapterRegistration.scope
        private val delegate by lazy {
            require(pkg.manifest.sourceId.value == scope.source && pkg.archiveSha256 == scope.digest)
            factory(pkg.manifest,scope).also { require(it.scope == scope) }
        }
        override val maxCalls get() = delegate.maxCalls
        override val output get() = delegate.output
        override fun bind(entryArguments: org.json.JSONArray) = delegate.bind(entryArguments)
    }
}
