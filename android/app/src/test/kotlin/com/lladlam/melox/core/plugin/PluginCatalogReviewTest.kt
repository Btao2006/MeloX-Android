package com.lladlam.melox.core.plugin

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PluginCatalogReviewTest {
    private val key by lazy { java.security.KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair() }
    private val expectedPublisher get() = PluginPackageTrust.sha256(key.public.encoded)
    private val source = "org.example.fixture"
    private val manifest get() = JSONObject().put("id",source).put("name","fixture").put("version","1.0.0")
        .put("apiVersion",2).put("entry","index.js").put("capabilities",JSONArray().put("albums"))
        .put("catalogReads",JSONArray().put(JSONObject().put("capability","albums").put("entry","albumDetail")
            .put("operation","album.info").put("revision",1).put("identityPolicy","anonymous")))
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
    @Test fun ownerReceiptBindsExternalAnchorSignedPackageExpiryAndProjection() {
        val url="https://music.example.org/catalog"
        val recipe="""{"version":1,"operation":"album.info","revision":1,"identityPolicy":"anonymous","endpoint":"https://music.example.org/catalog","method":"GET","inputs":{},"query":{},"body":null,"headers":{},"response":{"kind":"object","path":[],"fields":{"title":{"kind":"text","path":["title"],"max":96}}},"maxBytes":4096}"""
        val m=manifest.apply{getJSONArray("catalogReads").getJSONObject(0).put("descriptorSha256",PluginPackageTrust.sha256(recipe.toByteArray()))}
        val bytes=archive(m,signed=true)
        var now=1800000000000L
        val r=JSONObject().put("format","melox-owner-public-get/1").put("archive",PluginPackageTrust.sha256(bytes))
            .put("publisher",expectedPublisher).put("source","plugin:$source").put("entry","albumDetail").put("capability","albums")
            .put("operation","album.info").put("revision",1).put("expires",now+10000).put("endpoint",url).put("recipe",recipe)
        fun inspect(doc:JSONObject, pkg:ByteArray=bytes):OwnerCatalogReceipt{
            val b=doc.toString().toByteArray();return OwnerCatalogReceipt.inspect(pkg,b,PluginPackageTrust.sha256(b)){now}
        }
        val accepted=inspect(r)
        assertTrue(accepted.inspection.ready);assertTrue(accepted.details.contains(recipe))
        assertThrows(Exception::class.java){OwnerCatalogReceipt.inspect(bytes,r.toString().toByteArray(),"0".repeat(64)){now}}
        assertThrows(Exception::class.java){inspect(JSONObject(r.toString()).put("publisher","0".repeat(64)))}
        assertThrows(Exception::class.java){inspect(JSONObject(r.toString()).put("endpoint","https://else.example.org/test"))}
        assertThrows(Exception::class.java){inspect(JSONObject(r.toString()).put("recipe",recipe.replace("GET","POST")))}
        assertThrows(Exception::class.java){inspect(r,archive(m))}
        now+=10000;assertFalse(accepted.inspection.ready);now-=1000;assertFalse(accepted.inspection.ready)
    }
    @Test fun actualArchiveIsInspectableButNotInstallableAndCannotInheritLegacyOrMissingRules() {
        val bytes = archive(manifest)
        assertTrue(runCatching { PluginArchiveReader.read(bytes) }.isFailure)
        val pkg = PluginArchiveReader.inspect(bytes)
        assertEquals(PluginPackageTrust.sha256(bytes), pkg.archiveSha256)
        val review = PluginCatalogReview.open(bytes, emptyList())
        assertFalse(review.readyForExplicitReview)
        assertTrue(runCatching { review.confirm(pkg.archiveSha256,expectedPublisher,review.requested) }.isFailure)
        assertTrue(PluginPermissions.describe(pkg.manifest).contains("album.info"))
        assertTrue(PluginPermissions.expands(pkg.manifest.copy(apiVersion=1), pkg.manifest))
        assertTrue(PluginPermissions.expands(pkg.manifest,pkg.manifest.copy(apiVersion=1)))
        for (field in listOf("authentication","networkDomains","mediaDomainSuffixes","contributions","loginJarHost","lanCookie")) {
            assertTrue(field,runCatching { PluginArchiveReader.inspect(archive(manifest.put(field,JSONArray()))) }.isFailure)
        }
        val mixed = manifest.put("capabilities",JSONArray().put("playlistWrite"))
        mixed.getJSONArray("catalogReads").getJSONObject(0).put("capability","playlistWrite").put("entry","writablePlaylists")
        val readOnly = PluginArchiveReader.inspect(archive(mixed)).manifest
        assertTrue(PluginIpcPolicy.methodAllowed(readOnly,"writablePlaylists"))
        assertFalse(PluginIpcPolicy.methodAllowed(readOnly,"addTrackToPlaylist"))
        PluginIpcPolicy.requireDeclaredMethods(readOnly,setOf("writablePlaylists"))
        mixed.getJSONArray("catalogReads").getJSONObject(0).put("entry","addTrackToPlaylist")
        assertTrue(runCatching { PluginArchiveReader.inspect(archive(mixed)) }.isFailure)
        assertTrue(runCatching { PluginArchiveReader.inspect(archive(manifest,integrity=false)) }.isFailure)
        assertTrue(runCatching { PluginArchiveReader.inspect(archive(manifest.put("apiVersion",1))) }.isFailure)
    }
    @Test fun confirmationBindsExactArchiveAndOriginalInvocationBeforeAdapterRuns() {
        val bytes = archive(manifest,signed=true)
        val inspected = PluginArchiveReader.inspect(bytes)
        val scope = inspected.manifest.catalogReads.single().bind(inspected.manifest.sourceId.value,inspected.archiveSha256)
        var calls = 0
        val adapter = object:CatalogReadAdapter {
            override val scope = scope
            override val output = CatalogShape.Record(mapOf("title" to CatalogShape.Text(20)))
            override val maxCalls = 1
            override fun bind(entryArguments:JSONArray) = object:CatalogBoundRead {
                override val expectedArguments = mapOf("id" to entryArguments.getString(0))
                override fun isCurrent() = true
                override fun read(current:()->Boolean):JSONObject { check(current());calls++;return JSONObject().put("title","fixture") }
            }
        }
        assertFalse(PluginCatalogReview.open(bytes,listOf(adapter)).readyForExplicitReview)
        assertFalse(PluginCatalogReview.open(bytes,listOf(adapter),"b".repeat(64)).readyForExplicitReview)
        var constructed = 0
        val registration = CatalogAdapterRegistration(scope) { _,expected ->
            check(expected == scope);constructed++;adapter
        }
        val reviewed = PluginCatalogReview.openRegistered(bytes,listOf(registration),expectedPublisher)
        assertEquals(0,constructed)
        val pkg = reviewed.candidate
        assertTrue(reviewed.readyForExplicitReview)
        assertTrue(runCatching { reviewed.confirm("b".repeat(64),expectedPublisher,reviewed.requested) }.isFailure)
        assertTrue(runCatching { reviewed.confirm(pkg.archiveSha256,expectedPublisher,CatalogApproval(emptyList())) }.isFailure)
        var live = true
        val dispatch = PluginDispatch.capture(pkg,"albumDetail",JSONArray().put("18"),PluginCapability.Albums) { live }
        val consent = reviewed.confirm(pkg.archiveSha256,expectedPublisher,reviewed.requested)
        assertFalse(consent.matches(pkg.copy(script="different")))
        consent.claimTrial(pkg)
        assertTrue(runCatching { consent.claimTrial(pkg) }.isFailure)
        assertEquals(0,constructed)
        val session = consent.open(pkg,dispatch)
        assertEquals(1,constructed)
        val message = JSONObject().put("operation","catalogRead").put("id","album.info").put("args",JSONObject().put("id","18"))
        assertEquals("fixture",session.read(message).getJSONObject("data").getString("title"))
        val replacement = PluginArchiveReader.inspect(archive(manifest,signed=true,script="globalThis.meloxPlugin={albumDetail(){return false}}"))
        assertTrue(runCatching { consent.open(replacement, dispatch) }.isFailure)
        live=false
        assertFalse(session.isCurrent()); assertTrue(runCatching { session.read(message) }.isFailure)
        assertEquals(1,calls)
    }
    @Test fun signedDeclarativeReadRequiresIndependentDestinationAndProjectsOnlyReviewedFields() {
        val descriptor = """{"version":1,"operation":"album.info","revision":1,"identityPolicy":"anonymous","endpoint":"https://catalog.example.test/info","method":"GET","inputs":{"id":{"arg":0,"path":[],"kind":"positiveDecimalId","max":16}},"query":{"album":{"input":"id"}},"body":null,"headers":{},"response":{"kind":"object","path":["album"],"fields":{"title":{"kind":"text","path":["name"],"max":30}}},"maxBytes":1024}""".toByteArray()
        val value = manifest
        value.getJSONArray("catalogReads").getJSONObject(0).put("descriptorSha256",PluginPackageTrust.sha256(descriptor))
        val bytes = archive(value,signed=true)
        val pkg = PluginArchiveReader.inspect(bytes)
        val scope = pkg.manifest.catalogReads.single().bind(pkg.manifest.sourceId.value,pkg.archiveSha256)
        val receipt = CatalogRecipeReceipt(scope,"https://catalog.example.test/info","GET")
        assertTrue(runCatching { PluginCatalogRecipe.registration(receipt,descriptor + 32.toByte()) }.isFailure)
        assertTrue(runCatching { PluginCatalogRecipe.registration(CatalogRecipeReceipt(scope,"https://other.example.test/info","GET"),descriptor) }.isFailure)
        var count=0
        val registration = PluginCatalogRecipe.compile(receipt,descriptor,null) { https,query,body,pin,current ->
            require(current());val request=https.plan(query,body,pin)
            assertEquals("https://catalog.example.test/info?album=18",request.url.toString())
            assertEquals("GET",request.method)
            assertNull(request.header("Authorization"));count++
            JSONObject("""{"album":{"name":"title","token":"hidden"},"private":"never returned"}""")
        }
        val review=PluginCatalogReview.openRegistered(bytes,listOf(registration),expectedPublisher)
        assertTrue(review.readyForExplicitReview);assertEquals(0,count)
        val consent=review.confirm(pkg.archiveSha256,expectedPublisher,review.requested)
        var live=true
        val candidate=review.candidate
        consent.claimTrial(candidate)
        val session=consent.open(candidate,PluginDispatch.capture(candidate,"albumDetail",JSONArray().put("18"),PluginCapability.Albums) { live })
        val msg=JSONObject().put("operation","catalogRead").put("id","album.info")
        assertTrue(runCatching { session.read(msg.put("args",JSONObject().put("id","19"))) }.isFailure)
        assertEquals(0,count)
        val projected=session.read(msg.put("args",JSONObject().put("id","18"))).getJSONObject("data")
        assertEquals(1,projected.length());assertEquals("title",projected.getString("title"));assertEquals(1,count)
        live=false;assertTrue(runCatching { session.read(msg) }.isFailure);assertEquals(1,count)
    }
    @Test fun ownerBoundInstallationConsentExpiresAndCannotBeReplayedEvenOnSameSignedBytes() {
        val bytes=archive(manifest,signed=true)
        val inspected=PluginArchiveReader.inspect(bytes);val scope=inspected.manifest.catalogReads.single().bind(inspected.manifest.sourceId.value,inspected.archiveSha256)
        val reg=CatalogAdapterRegistration(scope) { _,_ -> error("staging or consent must not construct adapter") }
        val r=PluginCatalogReview.openRegistered(bytes,listOf(reg),expectedPublisher)
        var now=10_000L;var owner=true
        val h=PluginCatalogSessionInstall(r,{owner},{now})
        assertTrue(runCatching{h.approve(inspected.archiveSha256,"b".repeat(64),r.requested)}.isFailure)
        assertTrue(h.approve(inspected.archiveSha256,expectedPublisher,r.requested).matches(r.candidate))
        assertTrue(runCatching{h.approve(inspected.archiveSha256,expectedPublisher,r.requested)}.isFailure)
        now+=30*60_000L;assertFalse(h.current())
        val another=PluginCatalogSessionInstall(r,{owner},{now});assertTrue(another.current())
        owner=false;assertFalse(another.current());owner=true;assertFalse(another.current())
    }
    @Test fun retainedShelfRevalidatesEverythingAndNeverRestoresAnActiveGrant() {
        val root=java.nio.file.Files.createTempDirectory("melox-shelf-fixture").toFile()
        var time=100_000L
        fun store()=PluginRetainedCatalog(java.io.File(root,"noBackup"),{ time }) { dir ->
            java.nio.channels.FileChannel.open(dir.toPath(),java.nio.file.StandardOpenOption.READ).use { it.force(true) }
        }
        try {
            val bytes=archive(manifest,signed=true)
            val pkg=PluginArchiveReader.inspect(bytes);val source=pkg.manifest.sourceId.value
            val scope=pkg.manifest.catalogReads.single().bind(source,pkg.archiveSha256)
            var constructed=0;val registration=CatalogAdapterRegistration(scope) { _,_->constructed++;error("not granted") }
            fun review(value:ByteArray)=PluginCatalogReview.openRegistered(value,listOf(registration),expectedPublisher)
            val r=review(bytes);val owner=CatalogOwner("a".repeat(64)){true}
            val shelf=store()
            fun save(o:CatalogOwner=owner,body:ByteArray=bytes)=shelf.retain(o,body,r,pkg.archiveSha256,expectedPublisher,r.requested,1000)
            save()
            val f=java.io.File(root,"noBackup").listFiles()!!.single();val original=f.readBytes()
            val reopened=store().reopen(owner,source,::review)
            assertTrue(reopened.current());assertEquals(0,constructed)
            assertTrue(runCatching{store().reopen(CatalogOwner("b".repeat(64)){true},source,::review)}.isFailure)
            assertTrue(runCatching{store().reopen(owner,source) { PluginCatalogReview.openRegistered(it,emptyList(),expectedPublisher) }}.isFailure)
            assertTrue(runCatching{save(body=bytes+0.toByte())}.isFailure)
            var checks=0;assertTrue(runCatching{save(CatalogOwner(owner.fingerprint){++checks==1})}.isFailure)
            assertArrayEquals(original,f.readBytes());assertTrue(reopened.current())
            // One complete same-byte replacement still invalidates the prior generation.
            save();assertFalse(reopened.current())
            val again=store().reopen(owner,source,::review);assertTrue(again.current())
            val needle="anonymous".toByteArray()
            val changed=original.copyOf();val pos=(0..changed.size-needle.size).first{ start ->
                needle.indices.all{changed[start+it]==needle[it]} }
            changed[pos]='z'.code.toByte();f.writeBytes(changed)
            assertTrue(runCatching{store().reopen(owner,source,::review)}.isFailure)
            f.writeBytes(original.copyOf(original.size-1))
            assertTrue(runCatching{store().reopen(owner,source,::review)}.isFailure)
            f.writeBytes(original);time+=1000;assertFalse(again.current())
            // Do NOT call reopen while the wall clock is expired: observation by the live
            // handle itself must durably retire the matching record before a rollback.
            time-=1000;assertFalse(again.current());assertFalse(f.exists())
            assertTrue(runCatching{store().reopen(owner,source,::review)}.isFailure);save()
            val old=store().reopen(owner,source,::review);time+=500;save();time+=500
            assertFalse(old.current());assertTrue(f.exists());assertTrue(store().reopen(owner,source,::review).current())
            // Fail the directory sync during retirement, simulate old bytes visible from a failed write:
            // local policy stays unavailable even after wall rollback until an explicit replacement.
            val uncertain=PluginRetainedCatalog(f.parentFile!!,{time}) { error("synthetic I/O failure") }
            val failed=uncertain.reopen(owner,source,::review);val restoredBytes=f.readBytes()
            time+=500;assertFalse(failed.current());f.writeBytes(restoredBytes);time-=500
            assertTrue(runCatching{store().reopen(owner,source,::review)}.isFailure);save()
            val fresh=store().reopen(owner,source,::review);store().forget(owner,source)
            assertFalse(fresh.current());assertFalse(f.exists());assertEquals(0,constructed)
        } finally { root.deleteRecursively() }
    }
    @Test fun nativeDirectoryRequiresIndependentExactRulesAndNeverTrustsAnotherReviewInstance() {
        val bytes=archive(manifest,signed=true)
        val default=PluginCatalogDirectory.shipping.inspect(bytes)
        assertFalse(default.ready);assertTrue(default.explain().contains("仅可查看"))
        assertTrue(default.explain().contains(expectedPublisher))
        val pkg=default.review.candidate;val s=default.review.requested.grants.single();var nativeCurrent=true
        val registration=CatalogAdapterRegistration(s){_,_->error("preview cannot construct an adapter")}
        val rule=CatalogDirectoryRule(registration,"fixture only","none")
        fun directory(pub:String)=PluginCatalogDirectory(listOf(CatalogDirectoryPin(s.source,pkg.archiveSha256,pub,listOf(rule)){nativeCurrent}))
        assertFalse(directory("b".repeat(64)).inspect(bytes).ready)
        val approved=directory(expectedPublisher);val inspection=approved.inspect(bytes)
        assertTrue(inspection.ready);assertTrue(inspection.explain().contains("fixture only"))
        assertTrue(approved.existing(inspection.review).ready)
        val sameBytesOtherReview=PluginCatalogReview.openRegistered(bytes,listOf(registration),expectedPublisher)
        assertFalse(approved.existing(sameBytesOtherReview).ready)
        nativeCurrent=false;assertFalse(inspection.ready);assertFalse(approved.existing(inspection.review).ready)
    }
}
