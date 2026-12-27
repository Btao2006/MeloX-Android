package com.lladlam.melox.core.plugin

/** Native, independently audited policy. Neither package manifests, preview checkboxes nor the shelf
 * populate this directory. The detail strings describe the actual reviewed destination/credential use. */
internal class CatalogDirectoryRule(val registration:CatalogAdapterRegistration,val destination:String,val credentials:String) {
    init { require(listOf(destination,credentials).all { it.isNotBlank() && it.length<=512 && it.none(Char::isISOControl) }) }
}
internal class CatalogDirectoryPin(val source:String,val archive:String,val publisher:String,rules:List<CatalogDirectoryRule>,val current:()->Boolean) {
    val rules=rules.toList()
    init {
        require(archive.matches(Regex("[0-9a-f]{64}")) && publisher.matches(Regex("[0-9a-f]{64}")))
        require(this.rules.size in 1..64 && this.rules.all { it.registration.scope.source==source && it.registration.scope.digest==archive })
        require(this.rules.distinctBy { it.registration.scope }.size==this.rules.size)
    }
}
/** Store one review per immutable source+archive. A signature alone is not an execution policy. */
internal class PluginCatalogDirectory(pins:List<CatalogDirectoryPin> = emptyList()) {
    private val pins=pins.associateBy { it.source to it.archive }.also { require(it.size==pins.size) }
    // Only the same independently constructed review may be resumed; do not lend matching
    // labels to a different manager/trial review with different underlying adapters.
    private val origins=java.util.WeakHashMap<PluginCatalogReview,CatalogDirectoryPin>()
    class Inspection internal constructor(val review:PluginCatalogReview,internal val pin:CatalogDirectoryPin?) {
        val ready:Boolean get()=review.readyForExplicitReview && pin!=null && review.requested.grants.isNotEmpty() &&
            pin.rules.map { it.registration.scope }.toSet()==review.requested.grants && runCatching(pin.current).getOrDefault(false)
        fun explain():String = buildString {
            val pkg=review.candidate
            appendLine("来源：${pkg.manifest.sourceId.value}  ·  ${pkg.manifest.version}")
            appendLine("包 SHA-256：${pkg.archiveSha256}")
            appendLine("签名公钥指纹：${pkg.publisher?.fingerprint?:"未签名"}")
            for(s in review.requested.grants.sortedWith(compareBy({it.entry},{it.operation}))) {
                appendLine();appendLine("${s.capability} / ${s.entry} → ${s.operation} (r${s.revision})")
                appendLine("身份策略：${s.identityPolicy}");s.descriptorSha256?.let{appendLine("描述文件 SHA-256：$it")}
                val rule=pin?.rules?.singleOrNull { it.registration.scope==s }
                if(rule==null)appendLine("没有独立审核的目标和凭据范围")
                else { appendLine("读取目标：${rule.destination}");appendLine("凭据范围：${rule.credentials}") }
            }
            if(!ready)appendLine("\n仅可查看：此包缺少当前有效的完整独立审核，不能暂存或启用。")
        }.trimEnd()
    }
    fun inspect(bytes:ByteArray):Inspection {
        val frozen=bytes.copyOf();val parsed=PluginArchiveReader.inspect(frozen);require(parsed.manifest.apiVersion==2)
        val pin=pins[parsed.manifest.sourceId.value to parsed.archiveSha256]?.takeIf { it.publisher==parsed.publisher?.fingerprint && runCatching(it.current).getOrDefault(false) }
        val review=PluginCatalogReview.openRegistered(frozen,pin?.rules?.map { it.registration }.orEmpty(),pin?.publisher)
        if(pin!=null)synchronized(origins){origins[review]=pin}
        return Inspection(review,pin)
    }
    fun existing(review:PluginCatalogReview):Inspection {
        val pkg=review.candidate
        val pin=synchronized(origins){origins[review]}?.takeIf { it===pins[pkg.manifest.sourceId.value to pkg.archiveSha256] && it.publisher==review.expectedPublisher && it.publisher==pkg.publisher?.fingerprint }
        return Inspection(review,pin)
    }
    companion object {
        // Intentionally no reviewed shipping archives. Do not substitute V1 compatibility digests or package-provided signatures.
        val shipping=PluginCatalogDirectory()
    }
}
