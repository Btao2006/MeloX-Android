package com.lladlam.melox.core.plugin

import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okio.BufferedSink
import org.json.JSONObject
import java.net.Proxy
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Detached descriptor bytes are inert. The native reviewer must independently pin the archive
 * tuple AND descriptor AND credential destination before constructing a port. No default recipes. */
internal object PluginMutationRecipe {
    data class Receipt(val scope:CatalogScope,val descriptorDigest:String,val endpoint:String,val authorization:Boolean)
    interface Identity {
        val binding:PluginScopedMutation.Binding
        fun current():Boolean
        // Native host only, scoped to the reviewed endpoint. Never accept this from guest JS.
        fun authorizationValue():String?
    }
    private val name=Regex("[A-Za-z][A-Za-z0-9_]{0,39}")
    fun bind(receipt:Receipt,descriptor:ByteArray,action:PluginScopedMutation.Binding,id:String,favorite:Boolean,identity:Identity):PluginScopedMutation.Port =
        compile(receipt,descriptor,action,id,favorite,identity,::exchange)
    internal fun compile(receipt:Receipt,descriptor:ByteArray,action:PluginScopedMutation.Binding,id:String,favorite:Boolean,
        identity:Identity,send:(Request,()->Boolean)->JSONObject):PluginScopedMutation.Port {
        require(action.scope==receipt.scope && action.scope.entry=="setFavorite" && action.scope.capability=="favorites" &&
            action.scope.identityPolicy!="anonymous" && identity.binding==action)
        require(id.matches(Regex("[A-Za-z0-9_.:-]{1,128}")) && descriptor.size in 1..8192)
        val frozen=descriptor.copyOf()
        require(PluginPackageTrust.sha256(frozen)==receipt.descriptorDigest)
        val raw=Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(frozen)).toString()
        PluginJson.check(raw,8192)
        val d=JSONObject(raw)
        fun keys(obj:JSONObject,vararg names:String)=require(obj.keys().asSequence().toSet()==names.toSet())
        keys(d,"version","operation","revision","identityPolicy","endpoint","method","authorization","request","receipt")
        require(d.opt("version")==1 && d.opt("revision")==action.scope.revision && d.opt("operation")==action.scope.operation &&
            d.opt("identityPolicy")==action.scope.identityPolicy && d.opt("endpoint")==receipt.endpoint &&
            d.opt("authorization")==receipt.authorization && d.opt("method")=="POST")
        val url=receipt.endpoint.toHttpUrl()
        require(url.scheme=="https" && url.port==443 && url.username.isEmpty() && url.password.isEmpty() && url.query==null &&
            url.fragment==null && url.toString()==receipt.endpoint && url.host.contains('.') && url.host.any{it in 'a'..'z'} &&
            url.encodedPath.matches(Regex("/(?:[A-Za-z0-9_~-]+/)*[A-Za-z0-9_~-]+")))
        fun fields(key:String,vararg fixed:String):List<String> {
            val x=d.getJSONObject(key); keys(x,*fixed)
            return fixed.map { (x.opt(it) as? String)?.takeIf(name::matches) ?: error("INVALID_ARGUMENT") }
                .also{require(it.distinct().size==it.size)}
        }
        val req=fields("request","target","desired","nonce")
        val ack=fields("receipt","target","desired","nonce","committed")
        val sent=AtomicBoolean()
        return object:PluginScopedMutation.GatedPort {
            override val binding=action
            override val arguments=mapOf("id" to id,"favorite" to favorite)
            override fun isCurrent()=identity.binding==binding && identity.current()
            override fun dispatchApproved(proof:PluginScopedMutation.Proof):Boolean {
                val live=PluginScopedMutation.acceptProof(this,proof)
                fun active()=isCurrent() && live()
                check(sent.compareAndSet(false,true) && active()){"PERMISSION_DENIED"}
                val nonce=UUID.randomUUID().toString()
                val body=JSONObject().put(req[0],id).put(req[1],favorite).put(req[2],nonce).toString().toByteArray()
                val request=Request.Builder().url(url).post(object:RequestBody(){
                    override fun isOneShot()=true
                    override fun contentType()="application/json; charset=utf-8".toMediaType()
                    override fun contentLength()=body.size.toLong()
                    override fun writeTo(sink:BufferedSink){check(active());sink.write(body)}
                })
                if(receipt.authorization){
                    val header=requireNotNull(identity.authorizationValue());require(header.length in 1..4096 && header.none(Char::isISOControl))
                    request.header("Authorization",header)
                }
                check(active())
                val r=send(request.build(),::active)
                return active() && r.opt(ack[0])==id && r.opt(ack[1])==favorite && r.opt(ack[2])==nonce && r.opt(ack[3])==true
            }
        }
    }
    /** One direct bounded JSON exchange. Connection retries, redirects and proxy are all disabled.
     * No alternate destination/identity, no cookie jar/cache, no raw response to the plugin. */
    internal class ExchangeGuard(private val original:Request) {
        private val sent=AtomicBoolean()
        fun checkWire(actual:Request,current:()->Boolean){
            check(sent.compareAndSet(false,true) && current() && actual.url==original.url &&
                actual.method=="POST" && actual.body===original.body &&
                actual.header("Authorization")==original.header("Authorization")) { "PERMISSION_DENIED" }
        }
    }
    private fun exchange(request:Request,current:()->Boolean):JSONObject {
        val guard=ExchangeGuard(request)
        val client=OkHttpClient.Builder().proxy(Proxy.NO_PROXY).dns(PluginPublicDns(setOf(request.url.host)))
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).callTimeout(5,TimeUnit.SECONDS)
            .addNetworkInterceptor {chain ->
                guard.checkWire(chain.request(),current)
                chain.proceed(chain.request())
            }.build()
        try{
            check(current())
            client.newCall(request).execute().use {r->
                check(current() && r.code==200 && r.priorResponse==null && r.request.url==request.url)
                val mime=r.body.contentType()
                require(mime?.type=="application" && (mime.subtype=="json" || mime.subtype.endsWith("+json")))
                val source=r.body.source()
                require(r.body.contentLength()<=16384 && !source.request(16385))
                val bytes=source.readByteArray();require(bytes.size<=16384)
                val raw=Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
                PluginJson.check(raw,16384);check(current())
                return JSONObject(raw)
            }
        }finally{client.connectionPool.evictAll();client.dispatcher.executorService.shutdown()}
    }
}
