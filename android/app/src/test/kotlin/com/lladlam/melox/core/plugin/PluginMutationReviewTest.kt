package com.lladlam.melox.core.plugin

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PluginMutationReviewTest {
    private val key by lazy { java.security.KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair() }
    private val expectedPublisher get() = PluginPackageTrust.sha256(key.public.encoded)
    private val source = "org.example.fixture"
    private val manifest get() = JSONObject().put("id",source).put("name","fixture").put("version","1.0.0")
        .put("apiVersion",2).put("entry","index.js").put("capabilities",JSONArray().put("favorites"))
        .put("catalogMutations",JSONArray().put(JSONObject().put("capability","favorites").put("entry","setFavorite")
            .put("operation","fixture.favorite").put("revision",1).put("identityPolicy","bound")))
    private fun archive(value: JSONObject, integrity: Boolean = true, signed: Boolean = false, script: String = "globalThis.meloxPlugin={albumDetail(){}}") : ByteArray {
        val files = linkedMapOf("manifest.json" to value.toString().toByteArray(), "index.js" to script.toByteArray())
        if (integrity) files["integrity.json"] = JSONObject().put("version",1).put("files",
            JSONObject(files.mapValues { PluginPackageTrust.sha256(it.value) })).toString().toByteArray()
        if (signed) {
            val sig = java.security.Signature.getInstance("SHA256withRSA").apply {
                initSign(key.private); update("MeloX-package-v1\n".toByteArray()); update(files.getValue("integrity.json"))
            }.sign()
            files["publisher.json"] = JSONObject().put("algorithm","RSA-SHA256")
                .put("publicKey",java.util.Base64.getEncoder().encodeToString(key.public.encoded))
                .put("signature",java.util.Base64.getEncoder().encodeToString(sig)).toString().toByteArray()
        }
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip -> files.forEach { (name,bytes) -> zip.putNextEntry(ZipEntry(name));zip.write(bytes);zip.closeEntry() } }
        return output.toByteArray()
    }
    @Test fun authenticatedIndependentReviewAndOneGestureOnly() {
        val bytes=archive(manifest,signed=true)
        val scope=CatalogScope("plugin:"+source,PluginPackageTrust.sha256(bytes),"favorites","setFavorite","fixture.favorite",1,"bound")
        val b=PluginScopedMutation.Binding(scope,"account-1","install-1","gesture-1")
        var current=true
        fun open(payload:ByteArray=bytes,publisher:String=expectedPublisher,policy:CatalogScope=scope)=PluginMutationReview.open(payload,publisher,policy,b,"target",false){current}
        assertTrue(runCatching{PluginArchiveReader.inspect(bytes)}.isFailure)
        assertTrue(runCatching{PluginArchiveReader.read(bytes)}.isFailure)
        assertTrue(runCatching{open(archive(manifest,signed=false))}.isFailure)
        assertTrue(runCatching{open(publisher="b".repeat(64))}.isFailure)
        assertTrue(runCatching{open(policy=scope.copy(digest="b".repeat(64)))}.isFailure)
        assertTrue(runCatching{open(archive(manifest.put("catalogReads",JSONArray()),signed=true))}.isFailure)
        var sends=0
        val port=object:PluginScopedMutation.Port{
            override val binding=b;override val arguments=mapOf("id" to "target","favorite" to false)
            override fun isCurrent()=current;override fun dispatchOnce():Boolean{sends++;return true}
        }
        val r=open();val reopened=open();bytes.fill(0)
        val gesture=PluginScopedMutation.Ticket.fromExplicitConsent(b,port.arguments)
        assertTrue(runCatching{r.confirm(expectedPublisher,b.copy(accountRevision="wrong"),port.arguments,gesture,port)}.isFailure)
        assertTrue(runCatching{r.confirm(expectedPublisher,b,mapOf("id" to "other","favorite" to false),gesture,port)}.isFailure)
        val trial=r.confirm(expectedPublisher,b,port.arguments,gesture,port)
        assertTrue(runCatching{r.confirm(expectedPublisher,b,port.arguments,gesture,port)}.isFailure)
        assertTrue(runCatching{reopened.confirm(expectedPublisher,b,port.arguments,gesture,port)}.isFailure)
        val msg=JSONObject().put("operation","catalogMutate").put("id",scope.operation).put("args",JSONObject(port.arguments))
        assertTrue(runCatching{trial.onMessage(JSONObject(msg.toString()).put("operation","catalogRead"))}.isFailure)
        trial.onMessage(msg);assertEquals(1,sends);assertTrue(trial.onClosed(true).getJSONObject("data").getBoolean("committed"))
    }
}
