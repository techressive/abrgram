package app.abrgram.data

import java.io.Closeable
import java.io.File

class CacheLease(val file: File, private val release: () -> Unit): Closeable {
    private var closed = false
    @Synchronized override fun close() { if(!closed) { closed = true; release() } }
}
/** Active readers and offline copies are excluded from temporary-cache eviction. */
class MediaCache(val root: File, @Volatile var limitBytes: Long = 256L * 1024 * 1024) {
    private val readers = mutableMapOf<String, Int>()
    private val writes = mutableSetOf<String>()
    private val pendingDeletes = mutableSetOf<String>()
    init { root.mkdirs(); root.listFiles()?.filter { it.isFile && it.name.endsWith(".part") }?.forEach { it.delete() } }
    val usage = kotlinx.coroutines.flow.MutableStateFlow(size())
    fun file(key: String) = File(root, key).also { require(it.canonicalFile.parentFile == root.canonicalFile) }
    @Synchronized fun acquire(file: File): CacheLease {
        check(file.isFile)
        val key = file.canonicalPath
        readers[key] = (readers[key] ?: 0) + 1
        usage.value = size()
        file.setLastModified(System.currentTimeMillis())
        return CacheLease(file) { synchronized(this) { val count = readers.getValue(key) - 1; if(count == 0) { readers.remove(key); if(pendingDeletes.remove(key)) file.delete() } else readers[key] = count; trim() } }
    }
    @Synchronized fun commit(part: File, key: String): CacheLease {
        check(part.canonicalPath in writes)
        val target = file(key)
        check(part.renameTo(target))
        val lease = acquire(target)
        writes.remove(part.canonicalPath); trim()
        return lease
    }
    @Synchronized fun publishPinned(part: File?, target: File) {
        if(part != null) check(part.renameTo(target))
        check(target.isFile)
        pendingDeletes.remove(target.canonicalPath)
    }
    @Synchronized fun beginWrite(key: String): File = file(key).also { check(writes.add(it.canonicalPath)) { "writer already active" } }
    @Synchronized fun endWrite(file: File) { writes.remove(file.canonicalPath); trim() }
    @Synchronized fun deleteWhenUnused(file: File) { val key = file.canonicalPath; if((readers[key] ?: 0) > 0) pendingDeletes += key else file.delete() }
    @Synchronized fun cached(key: String): CacheLease? = file(key).takeIf { it.isFile }?.let(::acquire)
    @Synchronized fun trim(clear: Boolean = false) {
        val files = root.listFiles()?.filter { it.isFile }.orEmpty()
        var total = files.sumOf { it.length() }
        for(file in files.sortedBy { it.lastModified() }) {
            if(!clear && total <= limitBytes) break
            if((readers[file.canonicalPath] ?: 0) == 0 && file.canonicalPath !in writes) { val size = file.length(); if(file.delete()) total -= size }
        }
        usage.value = size()
    }
    @Synchronized fun size() = root.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
}
