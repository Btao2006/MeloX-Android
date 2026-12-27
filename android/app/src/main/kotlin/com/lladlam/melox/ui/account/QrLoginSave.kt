package com.lladlam.melox.ui.account

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import com.lladlam.melox.R
import com.lladlam.melox.ui.glass.MeloXSymbol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * 本地绘制（ZXing）的二维码存相册 —— 酷狗 / 汽水 / B 站共用。
 *
 * QQ 用的是服务端返回的图片 bytes，走它自己的 `saveQrImageToGallery`；这里接纯 Bitmap。
 * 存盘逻辑与网易 `saveNeteaseQrToGallery` 一致：Q+ 走 MediaStore，以下走 File + 媒体扫描。
 */
internal fun saveQrBitmapToGallery(
    context: Context,
    prefix: String,
    bitmap: Bitmap,
): String {
    val fileName = "MeloX-$prefix-${System.currentTimeMillis()}.png"
    val bytes = ByteArrayOutputStream().use { sink ->
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, sink)) { "二维码编码失败" }
        sink.toByteArray()
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/MeloX")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val target = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error(context.getString(R.string.account_image_create_failed))
        runCatching {
            resolver.openOutputStream(target)?.use { out -> out.write(bytes) }
                ?: error(context.getString(R.string.account_image_write_failed))
            resolver.update(
                target,
                ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) },
                null,
                null,
            )
        }.getOrElse { failure ->
            resolver.delete(target, null, null)
            throw failure
        }
    } else {
        @Suppress("DEPRECATION")
        val directory = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
            "MeloX",
        )
        check(directory.exists() || directory.mkdirs()) { context.getString(R.string.account_folder_create_failed) }
        val target = File(directory, fileName)
        FileOutputStream(target).use { out -> out.write(bytes) }
        MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf("image/png"), null)
    }
    return fileName
}

/**
 * 扫码页「保存到相册」按钮：统一处理存储权限（≤Android 9）、异步写盘、结果文案。
 * 按钮本体复用 QQ 页的 [QrActionButton]（同包 internal），保持全站玻璃语言一致。
 *
 * @param bitmapProvider 每次点击时现取当前二维码 Bitmap（换码后不保存旧图）。
 */
@Composable
internal fun QrBitmapSaveButton(
    bitmapProvider: () -> Bitmap?,
    fileNamePrefix: String,
    tint: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var actionMessage by remember { mutableStateOf<String?>(null) }

    fun performQrSave() {
        val bitmap = bitmapProvider() ?: return
        saving = true
        actionMessage = null
        scope.launch(Dispatchers.IO) {
            val result = runCatching { saveQrBitmapToGallery(context, fileNamePrefix, bitmap) }
            withContext(Dispatchers.Main) {
                saving = false
                actionMessage = result.fold(
                    onSuccess = { name -> context.getString(R.string.account_qr_saved, name) },
                    onFailure = { context.getString(R.string.account_qr_save_failed) },
                )
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) performQrSave() else {
            actionMessage = context.getString(R.string.account_qr_save_failed)
        }
    }

    LaunchedEffect(actionMessage) {
        val message = actionMessage ?: return@LaunchedEffect
        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    QrActionButton(
        onClick = {
            if (
                Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                performQrSave()
            }
        },
        icon = MeloXSymbol.Download,
        label = if (saving) {
            stringResource(R.string.account_saving)
        } else {
            stringResource(R.string.account_save_gallery)
        },
        tint = tint,
        enabled = enabled && !saving,
        modifier = modifier,
    )
}
