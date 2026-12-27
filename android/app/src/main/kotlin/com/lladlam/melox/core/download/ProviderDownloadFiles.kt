package com.lladlam.melox.core.download

import android.util.AtomicFile
import com.lladlam.melox.core.plugin.PluginJson
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException

/** No Context, jobs, network calls, or initialization writes. All production writers share one lock. */
internal class ProviderDownloadFiles(private val directory: File) {
    enum class Part(val nameOnDisk: String, val maxBytes: Int) {
        Index("index.json", 16 * 1024 * 1024), Tasks("tasks-v1.json", 1024 * 1024)
    }
    data class Generation(val index: String, val tasks: String)
    private fun raw(part: Part): String {
        val base = File(directory, part.nameOnDisk)
        return try {
            // AtomicFile.openRead() performs recovery renames/deletes. Observation must not.
            val backup = File(base.path + ".bak")
            (if (backup.isFile) backup else base).inputStream().use { input ->
                val bytes = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    require(bytes.size() + n <= part.maxBytes) { "download metadata too large" }
                    bytes.write(buffer, 0, n)
                }
                Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes.toByteArray())).toString()
            }
        } catch (missing: FileNotFoundException) {
            if (base.exists() || File(base.path + ".bak").exists() || !directory.isDirectory || !directory.canRead()) throw missing
            "[]"
        }
    }
    private fun parse(part: Part, raw: String): JSONArray {
        if (part == Part.Tasks) PluginJson.check(raw, part.maxBytes)
        return JSONArray(raw).also { if (part == Part.Tasks) require(it.length() <= 100) }
    }
    fun rows(part: Part): JSONArray = synchronized(lock) { parse(part, raw(part)) }
    fun generation(): Generation = synchronized(lock) { Generation(raw(Part.Index), raw(Part.Tasks)) }
    /** Write exactly one document atomically, conditional on *both* unchanged generations. Never multi-file rename. */
    fun ifCurrent(expected: Generation, action: () -> Unit): Boolean = synchronized(lock) {
        if (generation() != expected) false else { action(); true }
    }
    /**
     * Explicit staging only: one atomically published envelope owns BOTH candidate documents.
     * Production and older builds keep reading/writing v1. Refuse stale candidates after any
     * legacy change; never replay the candidate into v1. A build adopting this needs owner RC.
     */
    internal fun stage(expected: Generation, previous: Generation?, next: Generation): Boolean = synchronized(lock) {
        if (generation() != expected || staged(expected) != previous) return@synchronized false
        val file = AtomicFile(File(directory, "paired-v2.stage"))
        val index = checkedBytes(Part.Index, next.index)
        val tasks = checkedBytes(Part.Tasks, next.tasks)
        val out = file.startWrite()
        try {
            val data = java.io.DataOutputStream(out)
            data.writeInt(2)
            data.write(stamp(expected))
            data.writeInt(index.size); data.write(index)
            data.writeInt(tasks.size); data.write(tasks)
            data.flush()
            file.finishWrite(out)
        } catch (failure: Throwable) { file.failWrite(out); throw failure }
        true
    }
    internal fun staged(expected: Generation): Generation? = synchronized(lock) {
        if (generation() != expected) return@synchronized null
        val base = File(directory, "paired-v2.stage")
        if (!base.exists() && !File(base.path + ".bak").exists()) return@synchronized null
        AtomicFile(base).openRead().use { stream ->
            val input = java.io.DataInputStream(stream)
            require(input.readInt() == 2)
            val observed = ByteArray(32).also(input::readFully)
            // Never overwrite a stale or foreign stage. It stays available for explicit review.
            check(observed.contentEquals(stamp(expected))) { "legacy download generation changed" }
            fun readPart(part: Part): String {
                val size = input.readInt()
                require(size in 0..part.maxBytes)
                val bytes = ByteArray(size).also(input::readFully)
                return Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
                    .also { parse(part, it) }
            }
            Generation(readPart(Part.Index), readPart(Part.Tasks)).also { require(input.read() == -1) }
        }
    }
    private fun checkedBytes(part: Part, raw: String): ByteArray {
        require(raw.length <= part.maxBytes)
        val bytes = raw.toByteArray(Charsets.UTF_8)
        require(bytes.size <= part.maxBytes && bytes.toString(Charsets.UTF_8) == raw)
        parse(part, raw)
        return bytes
    }
    private fun stamp(value: Generation): ByteArray {
        val sha = java.security.MessageDigest.getInstance("SHA-256")
        val index = sha.digest(value.index.toByteArray(Charsets.UTF_8))
        val tasks = sha.digest(value.tasks.toByteArray(Charsets.UTF_8))
        return sha.digest(index + tasks)
    }
    fun update(part: Part, transform: (JSONArray) -> JSONArray) = synchronized(lock) {
        val previous = raw(part)
        val after = transform(parse(part, previous)).toString()
        val bytes = after.toByteArray(Charsets.UTF_8)
        require(bytes.size <= part.maxBytes)
        parse(part, after)
        if (previous == after) return@synchronized
        val file = AtomicFile(File(directory, part.nameOnDisk))
        val out = file.startWrite()
        try { out.write(bytes); file.finishWrite(out) }
        catch (t: Throwable) { file.failWrite(out); throw t }
    }
    private companion object { val lock = Any() }
}
