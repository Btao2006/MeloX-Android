import { test } from "node:test";
import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import vm from "node:vm";
const src = await readFile(new URL("../../android/app/src/main/kotlin/com/lladlam/melox/core/plugin/PluginIsolatedService.kt", import.meta.url), "utf8");
const bootstrap = src.split('private val CATALOG_BOOTSTRAP = """')[1].split('""".trimIndent()')[0];
async function run(script, entry, args, enabled, answer) {
  let finish;
  const result = new Promise(resolve => { finish = resolve; });
  const sent = [];
  const realm = vm.createContext({ __http: (i, payload) => {
    sent.push(JSON.parse(payload));
    queueMicrotask(() => realm.__settle(i, answer));
  }, __finish: (error, value) => finish({error, value: JSON.parse(value)}) });
  vm.runInContext(bootstrap, realm); vm.runInContext(script, realm);
  realm.__invoke(entry, args, enabled);
  return {...await result, sent};
}
const inspect = "globalThis.meloxPlugin={inspect: h=>Object.keys(h).sort(), albumDetail: (id,h)=>h.catalogRead('album.info',{id})};";
test("catalog-only worker has no V1 egress/account/storage; no grant means no read function", async () => {
  assert.deepEqual((await run(inspect, "inspect", [], false)).value, ["apiVersion","platform"]);
  assert.deepEqual((await run(inspect, "inspect", [], true)).value, ["apiVersion","catalogRead","platform"]);
  const denied = await run(inspect, "albumDetail", ["18"], false);
  assert.equal(denied.error, true); assert.deepEqual(denied.sent, []);
});
test("only the named read envelope crosses the worker bridge", async () => {
  const response = {status:200,data:{title:"fixture"}};
  const value = await run(inspect, "albumDetail", ["18"], true, {ok:true,value:response});
  assert.equal(value.error, false); assert.deepEqual(value.value, response);
  assert.deepEqual(value.sent, [{operation:"catalogRead",id:"album.info",args:{id:"18"}}]);
  const failure = await run(inspect, "albumDetail", ["18"], true, {ok:false});
  assert.equal(failure.error, true); assert.equal(failure.sent.length, 1);
});
test("catalog export validation is accountless and invokes no host port",async () => {
  const result = await run(inspect, "__validate", [], false);
  assert.deepEqual(result.value,["inspect","albumDetail"]); assert.deepEqual(result.sent,[]);
});
