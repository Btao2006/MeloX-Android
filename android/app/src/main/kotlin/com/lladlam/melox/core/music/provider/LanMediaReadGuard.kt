package com.lladlam.melox.core.music.provider

/** Captured generation and instance must still match at initial resolution and each media open. */
internal fun <P : Any> lanMediaReadGuard(bound: P, expectedGeneration: Long, generation: () -> Long,
    selected: () -> P?, sameServerAndAccount: () -> Boolean): () -> Boolean =
    { generation() == expectedGeneration && selected() === bound && sameServerAndAccount() }
