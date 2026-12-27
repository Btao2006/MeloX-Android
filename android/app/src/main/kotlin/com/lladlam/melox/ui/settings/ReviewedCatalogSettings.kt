package com.lladlam.melox.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.plugin.PluginCatalogSettingsController
import com.lladlam.melox.core.plugin.PluginManager
import kotlinx.coroutines.*

/** Separate V2 dialog: legacy installation, remembered publisher and account toggles are not approvals. */
@Composable
internal fun ReviewedCatalogSettings(manager:PluginManager,picked:ByteArray?,onClose:()->Unit) {
    val context=LocalContext.current
    val sessions by manager.plugins.collectAsState()
    val scope=rememberCoroutineScope()
    var controller by remember(manager,picked){mutableStateOf<PluginCatalogSettingsController?>(null)}
    var current by remember(manager,picked){mutableStateOf<PluginCatalogSettingsController.Selection?>(null)}
    var saved by remember(manager,picked){mutableStateOf(emptyList<String>())}
    var deleting by remember(manager,picked){mutableStateOf<SourceId?>(null)}
    var busy by remember(manager,picked){mutableStateOf(true)}
    var note by remember(manager,picked){mutableStateOf<String?>(null)}
    LaunchedEffect(manager,picked) {
        try {
            val c=withContext(Dispatchers.IO){runCatching{PluginCatalogSettingsController.forApp(context,manager)}.getOrNull()}
            controller=c
            if(picked!=null)current=withContext(Dispatchers.IO){c?.inspect(picked)?:PluginCatalogSettingsController.previewOnly(picked)}
            if(c==null)note="无法确认当前 Android 用户。只能查看，不能暂存或启用。"
            else {
                val list=withContext(Dispatchers.IO){runCatching{c.saved()}}
                list.onSuccess{saved=it}.onFailure{note="无法读取保存列表；未授予权限。"}
            }
        } catch(e:CancellationException){ throw e } catch(_:Exception) { note="无法验证所选文件的格式、完整性或签名。没有启用任何权限。" }
        finally {busy=false}
    }
    fun act(message:String?=null,op:(PluginCatalogSettingsController)->PluginCatalogSettingsController.Selection?) {
        val c=controller?:return
        if(busy)return
        busy=true;note=null
        scope.launch {
            try {
                val s=withContext(Dispatchers.IO){op(c)}
                current=s;note=message
                // Do not misreport a completed grant/revocation if only the later inventory refresh failed.
                val list=withContext(Dispatchers.IO){runCatching{c.saved()}}
                list.onSuccess{saved=it}.onFailure{note=listOfNotNull(message,"保存列表刷新失败，请重新打开管理页。").joinToString("\n")}
            } catch(e:CancellationException){throw e} catch(_:Exception){
                current=null;note="操作未能确认。请检查会话、保留记录和独立审核是否仍然有效，再重新查看。"
            } finally {busy=false}
        }
    }
    val s=current;val del=deleting
    AlertDialog(
        onDismissRequest={if(!busy)onClose()},
        title={Text(if(del!=null)"删除已保存的只读包？" else if(s!=null)"只读音源审核" else "管理只读音源（V2）")},
        text={
            Column(Modifier.fillMaxWidth().heightIn(max=460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement=Arrangement.spacedBy(8.dp)) {
                if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
                note?.let{Text(it,style=MaterialTheme.typography.bodySmall)}
                if(del!=null) {
                    Text(del.value)
                    Text("将撤销此来源的会话并删除当前 Android 用户保存的包。")
                    TextButton(enabled=!busy,onClick={deleting=null;act("已删除禁用包。"){it.forget(del);null}}){Text("确认删除并撤销")}
                } else if(s!=null) {
                    SelectionContainer {Text(s.inspection.explain(),style=MaterialTheme.typography.bodySmall)}
                    val expiredScreen=s.staged && sessions[s.inspection.review.candidate.manifest.sourceId]!==s.expected
                    if(expiredScreen)Text("这个会话已被撤销、到期或替换，请返回管理列表。")
                    else if(s.staged) {
                        Text(if(s.enabled)"当前状态：本会话已启用" else "当前状态：已暂存，未启用")
                        val entry=controller?.diagnosticEntry(s)
                        if(entry!=null) {
                            var input by remember(s){mutableStateOf("")}
                            Text("独立诊断：只请求上列匿名 GET 目标，不回退到内置音源。不会启用其他权限，也不改变全局播放。")
                            OutlinedTextField(input,{input=it.take(128)},enabled=!busy,singleLine=true,label={Text(if(entry=="search")"公开搜索词" else "该音源的公开歌曲 ID")})
                            TextButton(enabled=!busy && input.isNotBlank(),onClick={
                                val c=controller
                                if(c!=null && !busy){
                                    val arg=input;busy=true;note=null
                                    scope.launch {try {note=withContext(Dispatchers.IO){c.diagnose(s,arg)}}
                                        catch(e:CancellationException){throw e}
                                        catch(_:Exception){note="该独立音源无法完成诊断。未改用原生音源。"}finally{busy=false}}
                                }
                            }){Text("仅向此插件发送一次测试读取")}
                        }
                        if(!s.enabled) {
                            Text("启用仅适用于当前 Android 用户和上列全部读取范围，最长 30 分钟。不会保存包或在重启后自动启用。")
                            TextButton(enabled=!busy && s.inspection.ready,onClick={act("已在本会话启用。"){it.enable(s)}}){Text("授权上列范围并启用本次会话")}
                        }
                        if(s.canSave)TextButton(enabled=!busy && s.inspection.ready,onClick={act("已保存为禁用包；重新打开仍须确认启用。"){it.retain(s);null}}){Text("仅保存为禁用包（最多 7 天）")}
                        TextButton(enabled=!busy,onClick={act("已撤销该会话。"){it.revoke(s);null}}){ Text("撤销并移除本次会话") }
                    } else if(!s.inspection.ready && picked!=null && controller!=null && s.inspection.review.candidate.publisher!=null) {
                        key(s) { PublicReceiptImport(picked) { receipt ->
                            act("仅确认了本次独立审核；尚未暂存或启用。"){it.confirmPublicReceipt(s,receipt)}
                        } }
                    } else if(s.inspection.ready && controller!=null) {
                        Text("暂存不执行音源、不授予读取权限。")
                        TextButton(enabled=!busy,onClick={act{it.stage(s)}}){Text("仅暂存，不启用")}
                    }
                    TextButton(enabled=!busy,onClick={current=null;note=null}){Text("返回管理列表")}
                } else {
                    Text("使用设置中的“导入 / 更新插件包”查看签名及请求范围。只有与宿主独立审核记录完全匹配的只读包才能启用。")
                    Text("当前会话",style=MaterialTheme.typography.titleSmall)
                    val visible=sessions.values.filter{it.manifest.apiVersion==2}.sortedBy{it.manifest.sourceId.value}
                    if(visible.isEmpty())Text("无暂存或启用的只读来源")
                    for(st in visible)TextButton(enabled=!busy,onClick={act{requireNotNull(it.current(st))}}){
                        Text("${st.manifest.sourceId.value} · ${if(st.status==PluginManager.Status.Enabled)"已启用" else "未启用"}")
                    }
                    Text("已保存的禁用包",style=MaterialTheme.typography.titleSmall)
                    if(saved.isEmpty())Text("没有保存的包")
                    for(raw in saved) {
                        val id=SourceId.parse(raw)?:continue
                        Text(raw)
                        TextButton(enabled=!busy,onClick={act("已重新核验并暂存，尚未启用。"){it.reopen(id)}}){ Text("重新审核并打开（不启用）") }
                        TextButton(enabled=!busy,onClick={deleting=id;note=null}){Text("删除保存记录")}
                    }
                }
            }
        },
        confirmButton={TextButton(enabled=!busy,onClick=onClose){Text("关闭")}},
        dismissButton={if(del!=null)TextButton(enabled=!busy,onClick={deleting=null}){Text("取消删除")}},
    )
}
