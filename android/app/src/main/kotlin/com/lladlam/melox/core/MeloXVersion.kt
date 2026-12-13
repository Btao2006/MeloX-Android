package com.lladlam.melox.core

import com.lladlam.melox.BuildConfig

/** 统一的版本展示：`0.8.0 v31`（版本名 + versionCode）。 */
object MeloXVersion {
    val name: String get() = BuildConfig.VERSION_NAME
    val code: Int get() = BuildConfig.VERSION_CODE

    /** 设置页 / 关于页 / 更新提示统一用这个，避免各处只显示版本名或只显示 code。 */
    val display: String get() = "$name v$code"
}
