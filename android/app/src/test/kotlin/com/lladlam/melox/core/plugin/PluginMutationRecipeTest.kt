package com.lladlam.melox.core.plugin
import okhttp3.Request
import okio.Buffer
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*

class PluginMutationRecipeTest {
 private val spec=JSONObject("""{"version":1,"operation":"fixture.favorite","revision":1,"identityPolicy":"account","endpoint":"https://music.example.test/v2/favorite","method":"POST","authorization":false,"request":{"target":"t","desired":"v","nonce":"n"},"receipt":{"target":"target","desired":"desired","nonce":"nonce","committed":"done"}}""")
 private val scope=CatalogScope("plugin:org.fixture","b".repeat(64),"favorites","setFavorite","fixture.favorite",1,"account")
 private val action=PluginScopedMutation.Binding(scope,"account1","install","gesture")
 private val identity=object:PluginMutationRecipe.Identity{override val binding=action;override fun current()=true;override fun authorizationValue():String?=error("unexpected auth")}
 private fun port(bytes:ByteArray=spec.toString().toByteArray(),hash:String=PluginPackageTrust.sha256(bytes),target:String=spec.getString("endpoint"),
                  send:(Request,()->Boolean)->JSONObject)=PluginMutationRecipe.compile(PluginMutationRecipe.Receipt(scope,hash,target,false),bytes,action,"song",false,identity,send)
 @Test fun exactNonSecretPlanAndEchoedExplicitReceiptOnly(){
  var calls=0
  val p=port {req,live->
   calls++;assertTrue(live());assertEquals("POST",req.method);assertEquals(spec.getString("endpoint"),req.url.toString())
   assertTrue(req.headers.size==0 && req.body!!.isOneShot())
   val sink=Buffer();req.body!!.writeTo(sink);val v=JSONObject(sink.readUtf8())
   assertEquals(3,v.length());assertEquals("song",v.getString("t"));assertEquals(false,v.getBoolean("v"))
   JSONObject().put("target","song").put("desired",false).put("nonce",v.getString("n")).put("done",true)
  }
  assertTrue(runCatching{p.dispatchOnce()}.isFailure);assertEquals(0,calls)
  val gate=PluginScopedMutation.open(2,action,PluginScopedMutation.Ticket.fromExplicitConsent(action,p.arguments),p){true}
  val msg=JSONObject().put("operation","catalogMutate").put("id",scope.operation).put("args",JSONObject(p.arguments))
  assertTrue(gate.mutate(msg).getJSONObject("data").getBoolean("committed"))
  assertTrue(runCatching{gate.mutate(msg)}.isFailure);assertEquals(1,calls)
 }
 @Test fun neverAcceptsStaleAmbiguousOrSubstitutedReceiptOrDestination(){
  var calls=0
  val p=port{_,_->calls++;JSONObject().put("target","song").put("desired",false).put("done",true).put("nonce","old")}
  val mut=PluginScopedMutation.open(2,action,PluginScopedMutation.Ticket.fromExplicitConsent(action,p.arguments),p){true}
  val m=JSONObject().put("operation","catalogMutate").put("id",scope.operation).put("args",JSONObject(p.arguments))
  repeat(2){assertEquals("WRITE_OUTCOME_UNKNOWN",runCatching{mut.mutate(m)}.exceptionOrNull()?.message)}
  assertEquals(1,calls)
  assertTrue(runCatching{port(hash="0".repeat(64)){_,_->error("unused")}}.isFailure)
  assertTrue(runCatching{port(target="https://else.example.test/v2/favorite"){_,_->error("unused")}}.isFailure)
  for(k in listOf("url","method","Authorization")) {
    val altered=JSONObject(spec.toString()).put(k,"arbitrary").toString().toByteArray()
    assertTrue(runCatching{port(altered){_,_->error("unused")}}.isFailure)
  }
 }

 @Test fun interceptorGateAcceptsOneExactExchangeAndTimeoutIsNotADenial(){
  var sent=0
  val p=port{req,_->
   val guard=PluginMutationRecipe.ExchangeGuard(req)
   guard.checkWire(req){true}
   assertTrue(runCatching{guard.checkWire(req){true}}.isFailure)
   for(other in listOf(req.newBuilder().url("https://else.example.test/v2/favorite").build(),req.newBuilder().get().build(),
       req.newBuilder().header("Authorization","changed").build())){
    assertTrue(runCatching{PluginMutationRecipe.ExchangeGuard(req).checkWire(other){true}}.isFailure)
   }
   assertTrue(runCatching{PluginMutationRecipe.ExchangeGuard(req).checkWire(req){false}}.isFailure)
   sent++;throw java.net.SocketTimeoutException("fixture only")
  }
  val gate=PluginScopedMutation.open(2,action,PluginScopedMutation.Ticket.fromExplicitConsent(action,p.arguments),p){true}
  val msg=JSONObject().put("operation","catalogMutate").put("id",scope.operation).put("args",JSONObject(p.arguments))
  repeat(2){assertEquals("WRITE_OUTCOME_UNKNOWN",runCatching{gate.mutate(msg)}.exceptionOrNull()?.message)}
  assertEquals(1,sent)
 }
}
