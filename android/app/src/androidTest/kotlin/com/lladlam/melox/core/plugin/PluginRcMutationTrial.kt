package com.lladlam.melox.core.plugin

import android.app.Instrumentation
import android.content.Intent
import android.os.Bundle
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject
import com.lladlam.melox.core.music.provider.MusicProviderRegistry

/** Opt-in manual fixture (-e manualMutationTrial true). A human must tap the confirmation.
 * No provider, account, app package store, media, or network operations. */
internal object PluginRcMutationTrial {
    fun run(test:Instrumentation) {
        val key=java.security.KeyPairGenerator.getInstance("RSA").apply{initialize(2048)}.generateKeyPair()
        val signer=PluginPackageTrust.sha256(key.public.encoded)
        val manifest=JSONObject().put("id","org.fixture.favorite").put("name","Manual fixture").put("version","1.0.0")
            .put("apiVersion",2).put("entry","index.js").put("capabilities",JSONArray().put("favorites"))
            .put("catalogMutations",JSONArray().put(JSONObject().put("entry","setFavorite").put("capability","favorites")
                .put("operation","fixture.favorite").put("revision",1).put("identityPolicy","bound")))
        val js="""globalThis.meloxPlugin={async setFavorite(track,value,host){
          if('catalogRead' in host || 'http' in host || 'nativeCatalog' in host || host.account.id!=='fixture')throw Error();
          await host.catalogMutate('fixture.favorite',{id:track.id,favorite:value});
          return {forged:true}; }};"""
        val files=linkedMapOf("manifest.json" to manifest.toString().toByteArray(),"index.js" to js.toByteArray())
        files["integrity.json"]=JSONObject().put("version",1).put("files",JSONObject(files.mapValues{PluginPackageTrust.sha256(it.value)})).toString().toByteArray()
        val signature=java.security.Signature.getInstance("SHA256withRSA").apply{initSign(key.private)
            update("MeloX-package-v1\n".toByteArray());update(files.getValue("integrity.json"))}.sign()
        fun b64(v:ByteArray)=android.util.Base64.encodeToString(v,android.util.Base64.NO_WRAP)
        files["publisher.json"]=JSONObject().put("algorithm","RSA-SHA256").put("publicKey",b64(key.public.encoded)).put("signature",b64(signature)).toString().toByteArray()
        val archive=ByteArrayOutputStream().apply{ZipOutputStream(this).use{z->files.forEach{(k,v)->z.putNextEntry(ZipEntry(k));z.write(v);z.closeEntry()}}}.toByteArray()
        val scope=CatalogScope("plugin:org.fixture.favorite",PluginPackageTrust.sha256(archive),"favorites","setFavorite","fixture.favorite",1,"bound")
        val b=PluginScopedMutation.Binding(scope,"fixture-account-1","fixture-install-1",UUID.randomUUID().toString())
        val count=AtomicInteger()
        val port=object:PluginScopedMutation.Port{override val binding=b;override val arguments=mapOf("id" to "fixture-song","favorite" to true)
            override fun isCurrent()=true;override fun dispatchOnce()=count.incrementAndGet()==1}
        val blank=java.lang.reflect.Proxy.newProxyInstance(PluginRepository::class.java.classLoader,arrayOf(PluginRepository::class.java)){_,_,_->error("no package store") } as PluginRepository
        PluginManager(blank,MusicProviderRegistry(emptyList()),PluginManager.ProviderFactory{error("no production factory")}).use{manager->
            val prompt=manager.prepareMutationPrompt(archive,signer,scope,port,"fixture","本机模拟账号（不会联系音乐服务）","fixture-song",true)
            val context=test.targetContext
            val activity=test.startActivitySync(Intent().setClassName(context.packageName,"com.lladlam.melox.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            val done=CountDownLatch(1);val result=AtomicReference<Result<JSONObject>?>()
            try {
                test.runOnMainSync{prompt.show(activity){result.set(it);done.countDown()}}
                check(done.await(90,TimeUnit.SECONDS)){"等待人工确认超时"}
                val data=requireNotNull(result.get()).getOrThrow().getJSONObject("data")
                check(data.length()==3&&data.getString("id")=="fixture-song"&&data.getBoolean("favorite")&&data.getBoolean("committed")&&count.get()==1)
            } finally {test.runOnMainSync{activity.finish()}}
        }
    }
}
