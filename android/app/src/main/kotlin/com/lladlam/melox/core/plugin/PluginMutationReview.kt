package com.lladlam.melox.core.plugin

import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONObject

/** One signed, non-installable favorite-action proposal. No state store, default signer, registry or V1 bridge. */
internal class PluginMutationReview private constructor(
    private val verified:PluginArchiveReader.SignedMutationPayload, val scope:CatalogScope,
    private val pinnedPublisher:String, private val independentlyReviewedScope:CatalogScope,
    private val action:PluginScopedMutation.Binding, id:String, favorite:Boolean,
    private val currentAction:()->Boolean,
) {
    val arguments:Map<String,Any> = java.util.Collections.unmodifiableMap(mapOf("id" to id,"favorite" to favorite))
    val digest get()=verified.digest
    val publisher get()=verified.publisher
    private val consumed=AtomicBoolean()
    /** Native confirmation displays exact target/value/account revision/action; only then is a fresh ticket issued. */
    fun confirm(shownPublisher:String, shown:PluginScopedMutation.Binding, shownArgs:Map<String,Any>, gesture:PluginScopedMutation.Ticket, port:PluginScopedMutation.Port):Trial {
        require(shownPublisher==pinnedPublisher && publisher==pinnedPublisher && scope==independentlyReviewedScope &&
            action==shown && shown.scope==scope && shownArgs==arguments && gesture.binding==shown && gesture.arguments==arguments && port.binding==action && port.arguments==arguments)
        check(currentAction() && port.isCurrent()) { "PERMISSION_DENIED" }
        check(consumed.compareAndSet(false,true)) { "PERMISSION_DENIED" }
        return Trial(verified.script,PluginScopedMutation.open(2,action,gesture,port,currentAction))
    }
    /** Deliberately no entry to catalog/HTTP. A future dedicated IPC worker must finish through the host gate. */
    class Trial internal constructor(val script:String,private val gate:PluginScopedMutation) {
        fun onMessage(message:JSONObject)=gate.mutate(message)
        fun onClosed(workerCompleted:Boolean)=gate.finish(workerCompleted)
    }
    companion object {
        fun open(archive:ByteArray, expectedPublisher:String, independentlyReviewedScope:CatalogScope,
                 action:PluginScopedMutation.Binding,id:String,favorite:Boolean,currentAction:()->Boolean):PluginMutationReview {
            require(expectedPublisher.matches(Regex("[0-9a-f]{64}")) && id.length in 1..256 && !id.any(Char::isISOControl))
            val signed=PluginArchiveReader.inspectMutation(archive)
            require(signed.publisher==expectedPublisher)
            PluginJson.check(signed.manifest,32768)
            val m=JSONObject(signed.manifest)
            require(m.keys().asSequence().toSet()==setOf("id","name","version","entry","apiVersion","capabilities","catalogMutations"))
            require(m.opt("apiVersion")==2 && m.opt("entry")=="index.js" && m.opt("id") is String &&
                (m.opt("name") as? String)?.let {it.isNotBlank() && it.length<=120}==true &&
                (m.opt("version") as? String)?.let {it.length<=80 && PluginVersion.valid(it)}==true)
            val caps=m.getJSONArray("capabilities");require(caps.length()==1 && caps.opt(0)=="favorites")
            val rows=m.getJSONArray("catalogMutations");require(rows.length()==1)
            val rule=rows.getJSONObject(0)
            require(rule.keys().asSequence().toSet()==setOf("capability","entry","operation","revision","identityPolicy") &&
                rule.opt("capability")=="favorites" && rule.opt("entry")=="setFavorite")
            val declared=CatalogScope("plugin:"+m.getString("id"),signed.digest,"favorites","setFavorite",
                rule.opt("operation") as String,rule.opt("revision") as Int,rule.opt("identityPolicy") as String)
            require(declared==independentlyReviewedScope && declared==action.scope && currentAction())
            return PluginMutationReview(signed,declared,expectedPublisher,independentlyReviewedScope,action,id,favorite,currentAction)
        }
    }
}
