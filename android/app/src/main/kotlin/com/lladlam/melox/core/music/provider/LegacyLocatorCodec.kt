package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.*

/** Data-only adapter for an existing locator format. It cannot open a URI, check permissions,
 * select playback, or add a source. Callers retain Android Uri escaping and duplicate-key rules. */
internal class LegacyLocatorCodec(
    val sources: Set<MusicSource>,
    val decode: (String, (String) -> String?) -> ProviderTrackMetadata,
    val writer: LegacyLocatorWriter? = null,
)

internal class LegacyLocatorWriter(val type: Class<out ProviderTrackMetadata>,
    val append: (MusicTrack, (String, String) -> Unit) -> Unit)

internal inline fun <reified M : ProviderTrackMetadata> locatorWriter(
    crossinline append: (M, MusicTrack, (String, String) -> Unit) -> Unit,
): LegacyLocatorWriter = LegacyLocatorWriter(M::class.java) { track, add ->
    append(M::class.java.cast(track.providerMetadata), track, add)
}

internal class LegacyLocatorCatalog(codecs: List<LegacyLocatorCodec>) {
    private val decoders = buildMap {
        for (codec in codecs) for (source in codec.sources) check(put(source, codec.decode) == null)
    }
    private val writers = buildMap {
        for (codec in codecs) codec.writer?.let { check(put(it.type, it.append) == null) }
    }
    init { check(decoders.keys == MusicSource.entries.toSet()) }
    fun decode(id: MusicResourceId, query: (String) -> String?) = decoders.getValue(id.source)(id.value, query)
    fun encode(track: MusicTrack, append: (String, String) -> Unit) {
        // Old imports can carry a different provider's metadata. Never dispatch encoding by id.source.
        writers[track.providerMetadata.javaClass]?.invoke(track, append)
    }
}
