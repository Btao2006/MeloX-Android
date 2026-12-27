package com.lladlam.melox.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.lladlam.melox.core.plugin.OwnerCatalogReceipt
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream

@Composable
internal fun PublicReceiptImport(archive:ByteArray,confirm:(OwnerCatalogReceipt)->Unit) {
    val context=LocalContext.current;val scope=rememberCoroutineScope()
    var hash by remember{mutableStateOf("")};var result by remember{mutableStateOf<OwnerCatalogReceipt?>(null)}
    var busy by remember{mutableStateOf(false)};var error by remember{mutableStateOf(false)}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null){
            result=null;busy=true;error=false;val anchor=hash
            scope.launch {try {
                result=withContext(Dispatchers.IO){
                    val bytes=requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                        val out=ByteArrayOutputStream();val block=ByteArray(4096)
                        while(true){val n=input.read(block);if(n<0)break;require(n>0 && out.size()+n<=49152);out.write(block,0,n)}
                        out.toByteArray()
                    }
                    OwnerCatalogReceipt.inspect(archive,bytes,anchor)
                }
            }catch(e:CancellationException){throw e}catch(_:Exception){error=true}finally{busy=false}}
        }
    }
    Text("仅支持匿名公开 GET。先向你信任的独立审核人核对收据 SHA-256；不要使用插件发布者、压缩包或收据自身给出的值。无法独立核对时请勿继续。")
    OutlinedTextField(hash,{hash=it.trim();result=null;error=false},enabled=!busy,singleLine=true,label={Text("独立渠道取得的收据 SHA-256")})
    TextButton(enabled=!busy && hash.matches(Regex("[0-9a-f]{64}")),onClick={picker.launch(arrayOf("application/json","application/octet-stream","text/plain"))}){Text("选择单独的审核收据（仅查看）")}
    if(error)Text("收据无效、已过期或不匹配；没有更改授权。")
    result?.let { receipt ->
        Text(receipt.inspection.explain());Text(receipt.details)
        TextButton(enabled=!busy,onClick={confirm(receipt)}){Text("已独立核验上述范围，仅确认审核")}
    }
}
