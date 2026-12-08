package app.abrgram.data

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class MediaCacheTest {
    @get:Rule val temp = TemporaryFolder()
    private fun put(root: File, name: String, size: Int) = File(root, name).apply { writeBytes(ByteArray(size)) }
    @Test fun evictsOldestUnleasedContentFirst() {
        val root = temp.newFolder(); val cache = MediaCache(root, 6)
        val old = put(root, "old", 4).apply { setLastModified(1000) }
        val recent = put(root, "recent", 4).apply { setLastModified(2000) }
        cache.trim(); assertFalse(old.exists()); assertTrue(recent.exists())
    }
    @Test fun activeOversizedFileSurvivesUntilReaderCloses() {
        val root = temp.newFolder(); val cache = MediaCache(root, 4)
        val file = put(root, "large", 16); val lease = cache.acquire(file)
        cache.trim(clear = true); assertTrue(file.exists())
        lease.close(); assertFalse(file.exists())
    }
    @Test fun stalePartsAreRemovedButActiveWritesAreProtected() {
        val root = temp.newFolder(); val stale = put(root, "stale.part", 16)
        val cache = MediaCache(root, 4); assertFalse(stale.exists())
        val writing = cache.beginWrite("active.part").apply { writeBytes(ByteArray(16)) }
        cache.trim(clear = true); assertTrue(writing.exists())
        cache.endWrite(writing); assertFalse(writing.exists())
    }
    @Test fun publicationObtainsLeaseBeforeEviction() {
        val root = temp.newFolder(); val cache = MediaCache(root, 4)
        val part = cache.beginWrite("media.part").apply { writeBytes(ByteArray(32)) }
        val lease = cache.commit(part, "media")
        cache.trim(clear = true); assertTrue(lease.file.isFile)
        lease.close(); assertFalse(lease.file.exists())
    }
    @Test fun offlineRepinCancelsOldDeferredDeletion() {
        val cache = MediaCache(temp.newFolder(), 4)
        val offline = temp.newFolder(); val target = put(offline, "pin", 8)
        val oldReader = cache.acquire(target)
        cache.deleteWhenUnused(target); assertTrue(target.exists())
        val replacement = put(offline, "pin.part", 12)
        cache.publishPinned(replacement, target)
        oldReader.close(); assertTrue(target.exists()); assertEquals(12L, target.length())
        cache.trim(clear = true); assertTrue(target.exists())
    }
    @Test fun unpinWaitsForFinalReaderAndLeaseCloseIsIdempotent() {
        val cache = MediaCache(temp.newFolder(), 4); val file = put(temp.newFolder(), "pin", 8)
        val first = cache.acquire(file); val second = cache.acquire(file)
        cache.deleteWhenUnused(file); first.close(); first.close(); assertTrue(file.exists())
        second.close(); assertFalse(file.exists())
    }
    @Test fun cacheKeysCannotEscapeOwnedDirectory() {
        val cache = MediaCache(temp.newFolder())
        assertThrows(IllegalArgumentException::class.java) { cache.file("../secret") }
    }
}
