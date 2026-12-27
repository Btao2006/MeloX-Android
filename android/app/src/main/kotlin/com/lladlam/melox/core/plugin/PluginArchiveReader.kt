package com.lladlam.melox.core.plugin

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipInputStream

/** Reads bounded archives in memory; it never extracts attacker-supplied paths. */
object PluginArchiveReader {
    private const val MaxArchiveBytes = 4 * 1024 * 1024
    private const val MaxExpandedBytes = 8 * 1024 * 1024
    private const val MaxFiles = 64
    private val safeSegment = Regex("[A-Za-z0-9_-][A-Za-z0-9_.-]{0,127}")

    data class Package(val manifest: PluginManifest, val script: String, val archiveSha256: String = "",
        val publisher: PluginPackageTrust.Publisher? = null, val integrityChecked: Boolean = false)

    fun read(bytes: ByteArray): Package = read(bytes, preview = false)
    /** Verified, inert inspection only. Installation, update and restore still use read(). */
    internal fun inspect(bytes: ByteArray): Package = read(bytes, preview = true)
    private fun unpack(bytes:ByteArray):Map<String,ByteArray> {
        require(bytes.isNotEmpty() && bytes.size <= MaxArchiveBytes) { "invalid plugin archive size" }
        val files = linkedMapOf<String, ByteArray>()
        var total = 0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                require(!entry.isDirectory && name.length <= 512 && name.split('/').all {
                    it != "." && it != ".." && safeSegment.matches(it)
                }) { "invalid archive path" }
                require(name !in files && files.size < MaxFiles) { "duplicate or excessive archive entries" }
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = zip.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= MaxExpandedBytes) { "expanded plugin archive too large" }
                    out.write(buffer, 0, count)
                }
                files[name] = out.toByteArray()
                zip.closeEntry()
            }
        }
        return files
    }
    internal data class SignedMutationPayload(val manifest:String,val script:String,val digest:String,val publisher:String)
    /** Separate strict inspection; neither read() nor catalog inspect() admits a mutation package. */
    internal fun inspectMutation(bytes:ByteArray):SignedMutationPayload {
        require(bytes.size in 1..MaxArchiveBytes)
        val original=bytes.copyOf()
        val files=unpack(original)
        val publisher=requireNotNull(PluginPackageTrust.verify(files)) { "signed mutation package required" }
        require(files.keys==setOf("manifest.json","index.js","integrity.json","publisher.json"))
        val manifest=files.getValue("manifest.json").also {require(it.size<=32768)}
        val script=decode(files.getValue("index.js").also {require(it.size<=128*1024)}).also {require(it.isNotBlank())}
        return SignedMutationPayload(decode(manifest),script,PluginPackageTrust.sha256(original),publisher.fingerprint)
    }
    private fun read(bytes: ByteArray, preview: Boolean): Package {
        val files=unpack(bytes)
        val publisher = PluginPackageTrust.verify(files)
        val manifestBytes = files["manifest.json"] ?: error("missing manifest")
        require(manifestBytes.size <= 32 * 1024) { "manifest too large" }
        val manifest = if (preview) PluginManifestParser.inspect(decode(manifestBytes)) else PluginManifestParser.parse(decode(manifestBytes))
        require(manifest.apiVersion == 1 || "integrity.json" in files) { "scoped catalog requires archive integrity" }
        require(manifest.entry !in setOf("integrity.json", "publisher.json", "manifest.json")) { "reserved plugin entry" }
        val entry = files[manifest.entry] ?: error("missing plugin entry")
        require(entry.size <= 128 * 1024) { "plugin entry too large" }
        val script = decode(entry)
        require(script.isNotBlank()) { "empty plugin entry" }
        return Package(manifest, script, PluginPackageTrust.sha256(bytes), publisher, "integrity.json" in files)
    }

    private fun decode(bytes: ByteArray): String = Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes)).toString()
}
