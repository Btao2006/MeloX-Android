package com.lladlam.melox.core.plugin

import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.concurrent.atomic.AtomicBoolean

/** Manual trust anchor is the receipt hash obtained from the owner's independent reviewer,
 * not a value read from the archive, receipt, URL, or persisted picker state. Single public GET. */
internal class OwnerCatalogReceipt private constructor(internal val inspection:PluginCatalogDirectory.Inspection,
    val details:String) {
    companion object {
        fun inspect(archive:ByteArray, receipt:ByteArray, externalHash:String, now:()->Long=System::currentTimeMillis):OwnerCatalogReceipt {
            require(receipt.size in 1..49152 && externalHash.matches(Regex("[0-9a-f]{64}")))
            val bytes=receipt.copyOf()
            require(PluginPackageTrust.sha256(bytes)==externalHash)
            val text=Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
            PluginJson.check(text,49152)
            val r=JSONObject(text)
            require(r.keys().asSequence().toSet()==setOf("format","archive","publisher","source","entry","capability","operation","revision","expires","endpoint","recipe"))
            require(r.opt("format")=="melox-owner-public-get/1")
            val exp=r.opt("expires") as? Long ?: error("invalid expiry")
            val start=now();require(start>0 && exp>start && exp-start<=7L*24*60*60*1000)
            val expired=AtomicBoolean(false)
            val live={ val t=now();if(t<start || t>=exp)expired.set(true);!expired.get() }
            val recipe=r.getString("recipe");val recipeBytes=recipe.toByteArray(Charsets.UTF_8)
            PluginJson.check(recipe,32768)
            val doc=JSONObject(recipe)
            require(doc.getJSONObject("headers").length()==0 && doc.isNull("body"))
            val frozen=archive.copyOf()
            val s=CatalogScope(r.getString("source"),r.getString("archive"),r.getString("capability"),r.getString("entry"),
                r.getString("operation"),r.opt("revision") as? Int ?: error("invalid revision"),"anonymous",PluginPackageTrust.sha256(recipeBytes))
            val url=r.getString("endpoint")
            val registration=PluginCatalogRecipe.registration(CatalogRecipeReceipt(s,url,"GET"),recipeBytes)
            val rule=CatalogDirectoryRule(registration,"GET $url","匿名；不发送凭据或自定义请求头")
            val pin=CatalogDirectoryPin(s.source,s.digest,r.getString("publisher"),listOf(rule),live)
            val inspection=PluginCatalogDirectory(listOf(pin)).inspect(frozen)
            require(inspection.ready)
            val details="审核收据 SHA-256：$externalHash\n到期时间（UTC 毫秒）：$exp\n请求、输入与输出投影（完整描述）：\n$recipe"
            return OwnerCatalogReceipt(inspection,details)
        }
    }
}
