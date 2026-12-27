package com.lladlam.melox.core.plugin

/** Comparisons use parsed permissions, never publisher descriptions. */
object PluginPermissions {
    fun expands(previous: PluginManifest, next: PluginManifest): Boolean =
        previous.apiVersion != next.apiVersion || !previous.catalogReads.containsAll(next.catalogReads) ||
            !previous.networkDomains.containsAll(next.networkDomains) ||
            !previous.mediaDomainSuffixes.containsAll(next.mediaDomainSuffixes) ||
            !previous.capabilities.containsAll(next.capabilities) ||
            previous.authentication != next.authentication || previous.lanCookie != next.lanCookie ||
            previous.lanTokenHeader != next.lanTokenHeader ||
            !previous.contributions.map { it.slot }.containsAll(next.contributions.map { it.slot })

    fun describe(manifest: PluginManifest): String = buildString {
        append("API ").append(manifest.apiVersion)
        append("\n能力：").append(manifest.capabilities.joinToString { it.wireName }.ifEmpty { "无" })
        if (manifest.apiVersion == 2) {
            append("\n仅供核对，未授权、不能安装。没有通用 HTTP、媒体、文件或帐号接口。")
            for (r in manifest.catalogReads) append("\n").append(r.capability.wireName).append(" / ").append(r.entry)
                .append(" → ").append(r.operation).append(" v").append(r.revision).append(" (").append(r.identityPolicy).append(')')
                .append(r.descriptorSha256?.let { " · 描述 SHA-256: $it" }.orEmpty())
            return@buildString
        }
        append("\n网络域名：").append(manifest.networkDomains.sorted().joinToString().ifEmpty { "无网络权限" })
        if (manifest.mediaDomainSuffixes.isNotEmpty()) {
            append("\n媒体域名后缀（仅匿名 HTTPS 音流）：").append(manifest.mediaDomainSuffixes.sorted().joinToString { "*.$it" })
        }
        if (PluginCapability.PlaylistWrite in manifest.capabilities) {
            append("\n歌单写入：可向当前账号的可编辑歌单添加歌曲")
        }
        if (PluginCapability.PlaylistCreate in manifest.capabilities) {
            append("\n歌单创建：可在当前账号下创建歌单")
        }
        if (PluginCapability.PlaylistRename in manifest.capabilities) {
            append("\n歌单改名：可修改当前账号的可编辑歌单名称")
        }
        if (PluginCapability.PlaylistDelete in manifest.capabilities) {
            append("\n歌单删除：可删除当前账号的可编辑歌单")
        }
        if (PluginCapability.PlaylistRemoveMember in manifest.capabilities) {
            append("\n歌单成员移除：可移除当前账号可编辑歌单中的歌曲")
        }
        if (PluginCapability.Resolver in manifest.capabilities) {
            append("\n解析器：可返回任意 HTTP(S) 渐进式音频 URL（不要求域名白名单）")
        }
        if (manifest.contributions.isNotEmpty()) append("\n界面入口：").append(manifest.contributions.map { it.slot.wire }.distinct().joinToString())
        if (PluginCapability.LocalMedia in manifest.capabilities) append("\n本地音乐：可读取宿主已索引的歌曲资料，并请求播放对应歌曲")
        if (manifest.usesLan) append("\n局域网：仅连接用户授权的 NAS 地址")
        manifest.authentication?.let {
            append("\n认证：").append(it.type)
            append("\n凭据域名：").append(it.domains.sorted().joinToString().ifEmpty { "无" })
            if (it.loginDomains.isNotEmpty()) append("\n登录域名：").append(it.loginDomains.sorted().joinToString())
            if (it.fields.isNotEmpty()) append("\n会话字段：").append(it.fields.joinToString())
            if (it.domains.isNotEmpty() && it.type != "session") append("\n凭据请求头：").append(it.header)
            it.oauth?.let { oauth ->
                append("\n授权端点：").append(oauth.authorizationEndpoint)
                append("\nToken 端点：").append(oauth.tokenEndpoint)
                append("\n授权范围：").append(oauth.scopes.joinToString())
            }
        }
    }
}
