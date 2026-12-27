package com.lladlam.melox.core

import com.lladlam.melox.BuildConfig

/**
 * 统一的版本展示：`0.8.0 v3`。
 *
 * `v3` 不是 Android 的 versionCode，而是「0.8.0 这条正式版线上的第 3 次重发」——
 * 用于临时加功能 / 修 bug、但还不到下个版本的场景。取值来自构建属性
 * `meloxBuildRev`（见 app/build.gradle.kts），发布 tag 用 `0.8.0-v3`。
 */
object MeloXVersion {
    val name: String get() = BuildConfig.VERSION_NAME
    val code: Int get() = BuildConfig.VERSION_CODE

    /** 同一条正式版线上的重发序号，1 起。 */
    val rev: Int get() = BuildConfig.BUILD_REV

    val updateVersion: String get() = "$name-v$rev"
    val display: String get() = "$name v$rev"
}
