package com.lladlam.melox.ui.player

import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource

/** Native index keys belong to native Local tracks. A catalog role is not storage authority. */
internal inline fun <T> readNativeLyricsRecord(id: MusicResourceId, read: (String) -> T?): T? =
    if (id.sourceId.builtIn == MusicSource.Local) read(id.value) else null
