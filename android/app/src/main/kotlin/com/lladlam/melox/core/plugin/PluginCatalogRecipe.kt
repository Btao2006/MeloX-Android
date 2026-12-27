package com.lladlam.melox.core.plugin

import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** Source-owned data; never code. The binary tuple, recipe bytes, destination and credential-header
 * policy all require independent host review. The guest cannot supply any of them at invocation time. */
internal class CatalogRecipeReceipt(val scope: CatalogScope, val endpoint: String, val verb: String,
    credentialHeaders: Set<String> = emptySet()) {
    val credentialHeaders: Set<String> = java.util.Collections.unmodifiableSet(credentialHeaders.toSet())
    init { require(scope.descriptorSha256 != null) }
}

internal object PluginCatalogRecipe {
    /** Only this factory uses the actual fixed HTTPS port. There is no automatic registry or receipt. */
    fun registration(receipt: CatalogRecipeReceipt, bytes: ByteArray,
        identity: ((CatalogScope) -> PluginCatalogHttps.Identity?)? = null): CatalogAdapterRegistration =
        compile(receipt,bytes,identity) { https, q, b, pin, live -> https.read(q,b,pin,live) }

    internal fun compile(receipt: CatalogRecipeReceipt, bytes: ByteArray,
        identity: ((CatalogScope) -> PluginCatalogHttps.Identity?)?,
        fetch: (PluginCatalogHttps,JSONObject,JSONObject?,PluginCatalogHttps.Identity?,()->Boolean)->JSONObject): CatalogAdapterRegistration {
        require(bytes.size in 1..32768)
        val frozen = bytes.copyOf()
        require(PluginPackageTrust.sha256(frozen) == receipt.scope.descriptorSha256) { "PERMISSION_DENIED" }
        val raw = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(frozen)).toString()
        PluginJson.check(raw,32768)
        val doc = JSONObject(raw)
        doc.keysExactly("version","operation","revision","identityPolicy","endpoint","method","inputs","query","body","headers","response","maxBytes")
        val scope = receipt.scope
        require(doc.opt("version") == 1 && doc.opt("operation") == scope.operation && doc.opt("revision") == scope.revision &&
            doc.opt("identityPolicy") == scope.identityPolicy && doc.opt("endpoint") == receipt.endpoint && doc.opt("method") == receipt.verb)
        require((scope.identityPolicy == "anonymous") == (identity == null))
        val inputs = doc.getJSONObject("inputs").boundedFields(16).mapValues { (_,obj) ->
            obj.keysExactly("arg","path","kind","max")
            val arg = obj.small("arg",0,15); val path = obj.path();val kind = obj.name("kind")
            val max = obj.small("max",1,4096)
            require(kind in setOf("text","positiveInt","positiveDecimalId","boolean"))
            Input(arg,path,kind,max)
        }
        val querySpec = doc.getJSONObject("query")
        require(querySpec.boundedFields(32).values.all { it.has("input") || it.has("literal") })
        val query = fields(querySpec,inputs,0)
        val body = if (doc.isNull("body")) null else fields(doc.getJSONObject("body"),inputs,0)
        val headers = doc.getJSONObject("headers")
        require(headers.length() <= 10)
        val fixed = headers.keys().asSequence().associateWith { k -> (headers.opt(k) as? String)?.takeIf { it.length<=1024 } ?: error("INVALID_ARGUMENT") }
        val root = projection(doc.getJSONObject("response"),0)
        val schema = root.shape as? CatalogShape.Record ?: error("object projection required")
        val https = PluginCatalogHttps(scope,receipt.endpoint,receipt.verb,query.shape as CatalogShape.Record,
            body?.shape as? CatalogShape.Record,fixed,receipt.credentialHeaders,doc.small("maxBytes",1,512*1024))
        return CatalogAdapterRegistration(scope) { _,matched ->
            require(matched == scope)
            object:CatalogReadAdapter {
                override val scope = matched
                override val output = schema
                override val maxCalls = 1
                override fun bind(entryArguments: JSONArray): CatalogBoundRead {
                    val values = inputs.mapValues { (_,input) -> input.get(entryArguments) }
                    val pin = identity?.invoke(scope)
                    require((scope.identityPolicy == "anonymous") == (pin == null))
                    if (pin != null) require(pin.scope == scope && pin.current())
                    return object:CatalogBoundRead {
                        override val expectedArguments = values
                        override fun isCurrent() = pin?.current() != false
                        override fun read(current:()->Boolean):JSONObject {
                            check(current()) { "CANCELLED" }
                            val obj = fetch(https, query.render(values) as JSONObject, body?.render(values) as? JSONObject,pin,current)
                            check(current()) { "CANCELLED" }
                            return root.extract(obj) as JSONObject
                        }
                    }
                }
            }
        }
    }

    private data class Input(val index:Int,val path:List<String>,val kind:String,val max:Int) {
        val shape:CatalogShape get() = when(kind) {
            "positiveInt" -> CatalogShape.Integer(1,max.toLong())
            "boolean" -> CatalogShape.Flag
            else -> CatalogShape.Text(max)
        }
        fun get(args:JSONArray):Any {
            val v = walk(args.get(index),path)
            return when(kind) {
                "positiveInt" -> (v as? Int)?.takeIf { it in 1..max } ?: error("INVALID_ARGUMENT")
                "boolean" -> v as? Boolean ?: error("INVALID_ARGUMENT")
                else -> (v as? String)?.takeIf { it.isNotEmpty() && it.length<=max && (kind!="positiveDecimalId" || it.matches(Regex("[1-9][0-9]*"))) } ?: error("INVALID_ARGUMENT")
            }
        }
    }
    private class Expr(val shape:CatalogShape,val render:(Map<String,Any>)->Any)
    private fun fields(obj:JSONObject,inputs:Map<String,Input>,depth:Int):Expr {
        require(depth<=6)
        val fields = obj.boundedFields(32).mapValues { (_,v)->expr(v,inputs,depth+1) }
        return Expr(CatalogShape.Record(fields.mapValues{it.value.shape})) { values ->
            JSONObject().apply { fields.forEach { (k,v)->put(k,v.render(values)) } }
        }
    }
    private fun expr(obj:JSONObject,inputs:Map<String,Input>,depth:Int):Expr {
        require(depth<=6 && obj.length()==1)
        return when {
            obj.has("input") -> { val key=obj.name("input"); val input=inputs.getValue(key); Expr(input.shape) { it.getValue(key) } }
            obj.has("literal") -> {
                val value=obj.get("literal")
                val shape=when(value){ is String -> CatalogShape.Text(4096).also{it.project(value)}
                    is Int -> CatalogShape.Integer(value.toLong(),value.toLong()); is Boolean -> CatalogShape.Flag; else -> error("invalid literal") }
                Expr(shape){value}
            }
            obj.has("object") -> fields(obj.getJSONObject("object"),inputs,depth)
            obj.has("singleton") -> { val item=expr(obj.getJSONObject("singleton"),inputs,depth+1)
                Expr(CatalogShape.Items(item.shape,1)){JSONArray().put(item.render(it))} }
            else -> error("invalid catalog expression")
        }
    }
    private class Projection(val shape:CatalogShape,val extract:(Any)->Any)
    private fun projection(obj:JSONObject,depth:Int):Projection {
        require(depth<=7)
        val kind=obj.name("kind");val path=obj.path()
        return when(kind) {
            "object" -> {
                obj.keysExactly("kind","path","fields")
                val fields=obj.getJSONObject("fields").boundedFields(48).mapValues { (_,v)->projection(v,depth+1) }
                val shape=CatalogShape.Record(fields.mapValues{it.value.shape})
                Projection(shape){ raw ->
                    val at=walk(raw,path); require(at is JSONObject)
                    JSONObject().apply { fields.forEach { (k,v)->put(k,v.extract(at)) } }
                }
            }
            "array" -> {
                obj.keysExactly("kind","path","max","item")
                val max=obj.small("max",1,500);val child=projection(obj.getJSONObject("item"),depth+1)
                Projection(CatalogShape.Items(child.shape,max)){ raw ->
                    val at=walk(raw,path);require(at is JSONArray && at.length()<=max)
                    JSONArray().apply { for(i in 0 until at.length()) put(child.extract(at.get(i))) }
                }
            }
            else -> {
                val shape=when(kind) {
                    "text" -> { obj.keysExactly("kind","path","max");CatalogShape.Text(obj.small("max",1,65536)) }
                    "integer" -> { obj.keysExactly("kind","path","min","max");CatalogShape.Integer(obj.small("min",0,Int.MAX_VALUE).toLong(),obj.small("max",0,Int.MAX_VALUE).toLong()) }
                    "boolean" -> { obj.keysExactly("kind","path");CatalogShape.Flag }
                    else -> error("unsupported catalog projection")
                }
                Projection(shape){ shape.project(walk(it,path)) }
            }
        }
    }
    private fun JSONObject.keysExactly(vararg names:String) = require(keys().asSequence().toSet()==names.toSet())
    private fun JSONObject.name(key:String)=(opt(key) as? String)?.takeIf { it.matches(Regex("[a-zA-Z][a-zA-Z0-9_]{0,63}")) } ?: error("invalid name")
    private fun JSONObject.small(key:String,min:Int,max:Int)=(opt(key) as? Int)?.takeIf{it in min..max} ?: error("invalid integer")
    private val restricted=Regex("(?i)(token|password|cookie|authorization|credential|secret|session_?key|refresh_?token|access_?token)")
    private fun safe(key:String)=key.matches(Regex("[a-zA-Z][a-zA-Z0-9_]{0,63}")) && !restricted.containsMatchIn(key)
    private fun JSONObject.boundedFields(max:Int): Map<String,JSONObject> {
        require(length()<=max)
        return keys().asSequence().associateWith { key ->require(safe(key));getJSONObject(key) }
    }
    private fun JSONObject.path():List<String> {
        val p=getJSONArray("path");require(p.length()<=8)
        return (0 until p.length()).map{(p.opt(it) as? String)?.takeIf(::safe) ?: error("invalid catalog path")}
    }
    private fun walk(value:Any,path:List<String>):Any = path.fold(value) { v,k -> (v as? JSONObject)?.get(k) ?: error("invalid catalog row") }
}
