package com.lladlam.melox.core.provider.qishui

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.LegacySongActionPolicy

internal val qishuiSongActionPolicy = LegacySongActionPolicy(
    source = MusicSource.Qishui,
    publicLink = { "https://music.douyin.com/qishui/song/$it" },
)
