package com.lladlam.melox.core.plugin
import com.lladlam.melox.core.account.InMemorySharedPreferences
import com.lladlam.melox.core.provider.local.LocalMusicRepository
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SignedLocalMutationTest {
    private val key by lazy { java.security.KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair() }
    private val publisher get()=PluginPackageTrust.sha256(key.public.encoded)
    private val method="createPlaylist"
    private val manifest get()=JSONObject().put("id","org.melox.local").put("name","Local fixture").put("version","1.0.0")
        .put("apiVersion",2).put("entry","index.js").put("capabilities",JSONArray(listOf("localMedia","playlistCreate")))
        .put("catalogMutations",JSONArray().put(JSONObject().put("capability","playlistCreate").put("entry",method)
            .put("operation","local.index.mutation.v1").put("revision",1).put("identityPolicy","localIndexWrite")))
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

    private val bytes by lazy { archive(manifest,signed=true) }
    private val scope get()=CatalogScope("plugin:org.melox.local",PluginPackageTrust.sha256(bytes),"playlistCreate",method,"local.index.mutation.v1",1,"localIndexWrite")
    private fun msg(phase:String, intent:String, report:JSONObject?=null)=JSONObject().put("operation","localMedia.indexMutation").put("input",
        JSONObject().put("phase",phase).put("intent",JSONObject(intent)).apply {
            if(report!=null) put("lease",report.getString("lease")).put("generation",report.getString("generation"))
        })
    @Test fun rejectsUnsignedBroaderSiblingAndFavoriteDeclarationsWithoutGrant() {
        fun bad(archive:ByteArray)=runCatching { SignedLocalMutation.inspect(archive,publisher,scope.copy(digest=PluginPackageTrust.sha256(archive))) }.isFailure
        assertTrue(bad(archive(manifest)))
        assertTrue(bad(archive(manifest.put("networkDomains",JSONArray()),signed=true)))
        assertTrue(bad(archive(manifest.put("id","org.other.local"),signed=true)))
        assertTrue(bad(archive(manifest.put("capabilities",JSONArray().put("favorites")),signed=true)))
        assertTrue(runCatching { SignedLocalMutation.inspect(bytes,"1".repeat(64),scope) }.isFailure)
        assertTrue(runCatching { SignedLocalMutation.inspect(bytes,publisher,scope.copy(entry="deletePlaylist")) }.isFailure)
        assertTrue(runCatching { PluginArchiveReader.read(bytes) }.isFailure)
    }
    @Test fun exactDisplayedIdentityTwoDistinctCallsAndHostReceiptOnly() {
        val r=SignedLocalMutation.inspect(bytes,publisher,scope)
        val a=SignedLocalMutation.Action.capture(scope,"install-1","device-1",JSONArray().put("My list")){true}
        val repo=LocalMusicRepository(InMemorySharedPreferences())
        val prompt=r.bind(a,repo,{true},{true});val second=r.bind(a,repo,{true},{true})
        assertTrue(runCatching { prompt.confirmFromNativeGesture(prompt.display.copy(intent="other")) }.isFailure)
        val t=prompt.confirmFromNativeGesture(prompt.display)
        assertTrue(runCatching {second.confirmFromNativeGesture(second.display)}.isFailure)
        t.bindWorker();assertTrue(runCatching {t.bindWorker()}.isFailure)
        assertTrue(runCatching {t.onMessage(1,JSONObject().put("operation","catalogMutate"))}.isFailure)
        val prepared=t.onMessage(1,msg("prepare",a.intent));assertTrue(repo.playlists().isEmpty())
        val committed=t.onMessage(2,msg("commit",a.intent,prepared));assertEquals(1,repo.playlists().size)
        committed.put("created",JSONObject().put("id","from-worker"))
        val authoritative=t.finish(true)
        assertEquals(repo.playlists().single().id,authoritative.getJSONObject("created").getString("id"))
        assertTrue(runCatching {t.onMessage(2,msg("commit",a.intent,prepared))}.isFailure)
    }
    @Test fun cancelledBeforeCommitOrMissingTerminalNeverReplayOrReportSuccess() {
        for(dropAfterCommit in listOf(false,true)) {
            val repo=LocalMusicRepository(InMemorySharedPreferences());var grant=true
            val a=SignedLocalMutation.Action.capture(scope,"install","device",JSONArray().put("one")){true}
            val p=SignedLocalMutation.inspect(bytes,publisher,scope).bind(a,repo,{grant},{true})
            val t=p.confirmFromNativeGesture(p.display);t.bindWorker()
            val preparation=t.onMessage(1,msg("prepare",a.intent))
            if(dropAfterCommit)t.onMessage(2,msg("commit",a.intent,preparation)) else grant=false
            val failure=runCatching { t.finish(false) }.exceptionOrNull()
            assertEquals(if(dropAfterCommit) "WRITE_OUTCOME_UNKNOWN" else "PERMISSION_DENIED",failure?.message)
            grant=true;assertTrue(runCatching {t.onMessage(2,msg("commit",a.intent,preparation))}.isFailure)
            assertEquals(if(dropAfterCommit) 1 else 0,repo.playlists().size)
        }
    }
}
