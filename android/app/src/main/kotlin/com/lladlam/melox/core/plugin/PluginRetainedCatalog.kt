package com.lladlam.melox.core.plugin

import android.content.Context
import android.system.Os
import android.system.OsConstants
import java.io.*
import java.util.concurrent.atomic.AtomicLong

/** Host-generated opaque identity, not a username/credential or package-controlled identifier. */
internal class CatalogOwner(val fingerprint:String,val current:()->Boolean) {
    init { require(fingerprint.matches(Regex("[a-f0-9]{64}"))) }
}

/** Optional, disabled-only shelf in private no-backup storage. A disk record is never an approval
 * to execute. Reopen needs independent current trust policy, reinspection and another enable action. */
internal class PluginRetainedCatalog internal constructor(private val directory:File,
    private val now:()->Long, private val syncDir:(File)->Unit) {
    companion object {
        const val MAX_AGE=7L*24*60*60*1000
        private const val MAGIC=0x4d584352
        private const val ARCHIVE_LIMIT=4*1024*1024
        private val lock=Any()
        private val generations=mutableMapOf<String,AtomicLong>()
        // A failed remove/fsync must not enable reopen solely because the wall clock moved backwards.
        // Cleared only by a new explicitly confirmed, successfully synced replacement.
        private val unavailable=mutableSetOf<String>()
        fun forApp(context:Context)=PluginRetainedCatalog(File(context.applicationContext.noBackupFilesDir.canonicalFile,"reviewed-read-v2"),
            System::currentTimeMillis) { dir ->
            require(dir.isDirectory)
            val fd=Os.open(dir.path,OsConstants.O_RDONLY,0)
            try { Os.fsync(fd) } finally { Os.close(fd) }
        }
    }
    data class Restored(val review:PluginCatalogReview,val current:()->Boolean)
    private fun file(owner:CatalogOwner,source:String):File {
        require(source.matches(Regex("plugin:[a-z][a-z0-9.-]{2,127}")))
        require(directory.canonicalFile==directory.absoluteFile)
        val key=PluginPackageTrust.sha256((owner.fingerprint+"|"+source).toByteArray(Charsets.UTF_8))
        return File(directory,"$key.bin").also { require(it.canonicalFile==it.absoluteFile) }
    }
    private fun scopes(r:PluginCatalogReview)=r.requested.grants.map {
        listOf(it.source,it.digest,it.capability,it.entry,it.operation,it.revision.toString(),it.identityPolicy,it.descriptorSha256.orEmpty()).joinToString("|")
    }.sorted()
    private fun clock()=now().also{require(it>0)}
    private fun live(o:CatalogOwner)=runCatching(o.current).getOrDefault(false)
    private fun generation(f:File)=generations.getOrPut(f.path){AtomicLong(0)}
    private fun retire(f:File,g:AtomicLong,expected:Long) = synchronized(lock) {
        if(g.get()!=expected)return@synchronized
        unavailable+=f.path;g.incrementAndGet()
        if(f.exists())require(f.delete()) { "failed to retire retained record" }
        syncDir(directory)
    }
    fun retain(owner:CatalogOwner,archive:ByteArray,review:PluginCatalogReview,confirmedArchive:String,
        confirmedPublisher:String,selected:CatalogApproval,retentionMillis:Long) = synchronized(lock) {
        check(live(owner));require(retentionMillis in 1..MAX_AGE && archive.size in 1..ARCHIVE_LIMIT)
        val bytes=archive.copyOf()
        require(PluginPackageTrust.sha256(bytes)==confirmedArchive && review.requested.grants.isNotEmpty())
        // Genuine independent pinned review; selected is all and only the displayed scopes.
        review.confirm(confirmedArchive,confirmedPublisher,selected)
        val source=review.candidate.manifest.sourceId.value
        val f=file(owner,source);val issued=clock();val expires=Math.addExact(issued,retentionMillis)
        if(!directory.isDirectory){require(directory.mkdir() || directory.isDirectory);syncDir(directory.parentFile!!)}
        // Process-local store under this lock; a death before rename can leave only our private temp.
        directory.listFiles { _,name -> name.startsWith("review-") && name.endsWith(".pending") }?.forEach { it.delete() }
        val tmp=File.createTempFile("review-", ".pending",directory)
        try {
            FileOutputStream(tmp).use { stream ->
                val d=DataOutputStream(BufferedOutputStream(stream))
                d.writeInt(MAGIC);d.writeInt(1);d.writeUTF(owner.fingerprint);d.writeUTF(source)
                d.writeUTF(confirmedArchive);d.writeUTF(confirmedPublisher);d.writeLong(issued);d.writeLong(expires)
                val rows=scopes(review);d.writeInt(rows.size);rows.forEach(d::writeUTF)
                d.writeInt(bytes.size);d.write(bytes);d.flush();stream.fd.sync()
            }
            check(live(owner) && clock() in issued until expires)
            // Android private Linux filesystem: same-directory rename atomically replaces the old entry.
            require(tmp.renameTo(f)) { "catalog shelf commit failed" }
            generation(f).incrementAndGet();unavailable+=f.path
            syncDir(directory);unavailable-=f.path
        } finally { if(tmp.exists())tmp.delete() }
    }
    /** Caller supplies CURRENT independently reviewed publisher and registry; never infer either from disk. */
    fun reopen(owner:CatalogOwner,source:String,reviewer:(ByteArray)->PluginCatalogReview):Restored = synchronized(lock) {
        check(live(owner))
        val f=file(owner,source);require(f.path !in unavailable && f.isFile && f.length() in 1L..(ARCHIVE_LIMIT+131072L))
        DataInputStream(BufferedInputStream(FileInputStream(f))).use { d ->
            require(d.readInt()==MAGIC && d.readInt()==1 && d.readUTF()==owner.fingerprint && d.readUTF()==source)
            val digest=d.readUTF();val publisher=d.readUTF();val issued=d.readLong();val expires=d.readLong()
            require(issued>0 && expires>issued && expires-issued in 1L..MAX_AGE)
            val wall=clock()
            if(wall>=expires) {
                val generation=generation(f);retire(f,generation,generation.get())
                error("reviewed catalog retention expired")
            }
            require(wall>=issued)
            val rows=List(d.readInt().also{require(it in 1..64)}){d.readUTF()}
            val bytes=ByteArray(d.readInt().also{require(it in 1..ARCHIVE_LIMIT)});d.readFully(bytes);require(d.read()==-1)
            require(PluginPackageTrust.sha256(bytes)==digest)
            val r=reviewer(bytes)
            require(r.readyForExplicitReview && r.candidate.manifest.sourceId.value==source && r.candidate.archiveSha256==digest &&
                r.expectedPublisher==publisher && scopes(r)==rows && r.requested.grants.isNotEmpty())
            val g=generation(f);val expected=g.get()
            val revoked=java.util.concurrent.atomic.AtomicBoolean(false)
            fun valid():Boolean {
                if(revoked.get())return false
                val ok=runCatching {
                    if(g.get()!=expected) false else {
                        val wall=clock()
                        if(wall>=expires) { retire(f,g,expected);false }
                        else wall>=issued && live(owner) && g.get()==expected
                    }
                }.getOrDefault(false)
                if(!ok) revoked.set(true)
                return ok && !revoked.get()
            }
            check(valid());Restored(r,::valid)
        }
    }
    /** Catalog management inventory only. Header data is untrusted: do not read scripts, adapters or
     * treat a listed ID as approved. Ignore any record not also keyed to this owner and source. */
    fun sources(owner:CatalogOwner):List<String> = synchronized(lock) {
        if (!live(owner) || !directory.isDirectory || directory.canonicalFile!=directory.absoluteFile) return@synchronized emptyList()
        directory.listFiles { _,name -> name.matches(Regex("[a-f0-9]{64}\\.bin")) }.orEmpty().mapNotNull { f ->
            runCatching {
                require(f.isFile && f.absoluteFile==f.canonicalFile && f.length() in 1L..(ARCHIVE_LIMIT+131072L))
                DataInputStream(BufferedInputStream(FileInputStream(f))).use { d ->
                    require(d.readInt()==MAGIC && d.readInt()==1 && d.readUTF()==owner.fingerprint)
                    d.readUTF().also{require(file(owner,it)==f)}
                }
            }.getOrNull()
        }.distinct().sorted()
    }
    /** Explicit removal invalidates all existing restored handles before returning. */
    fun forget(owner:CatalogOwner,source:String):Unit=synchronized(lock) {
        check(live(owner));val f=file(owner,source)
        val g=generation(f)
        if(f.exists())retire(f,g,g.get()) else { g.incrementAndGet(); Unit }
    }
}
