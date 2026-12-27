package com.lladlam.melox.core.provider.kugou

import com.lladlam.melox.core.music.model.MusicSource

/** Legacy bridge only. Neither credential fields nor the account stamp are serialised to guest code. */
internal object KugouLinkedIdentity {
    fun matchesKugouGrant(legacy: MusicSource, session: KugouSession,
        fields: Map<String, String>): Boolean = legacy in setOf(MusicSource.Kugou, MusicSource.KugouLite) &&
        session.isLoggedIn && session.platform.isLite == (legacy == MusicSource.KugouLite) &&
        fields["userid"] == session.userId.toString() && fields["token"] == session.token &&
        fields["mid"] == session.mid && fields["dfid"] == session.dfid.ifBlank { "-" }

    fun kugouScope(source: MusicSource, session: KugouSession): String? =
        if (source in setOf(MusicSource.Kugou, MusicSource.KugouLite) && session.isLoggedIn && session.platform.isLite == (source == MusicSource.KugouLite))
            com.lladlam.melox.core.plugin.PluginPackageTrust.sha256(listOf(source.storageValue, session.userId.toString(),
                session.token, session.mid, session.dfid.ifBlank { "-" }).joinToString("\u0000").toByteArray()) else null
}
