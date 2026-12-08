package app.abrgram.data

import app.abrgram.transfer.*
import org.junit.Assert.*
import org.junit.Test

class BrowseQueueTest {
    private fun row(id: String, status: String = "queued", order: Long = 0, progress: Int = 0) = Transfer(id, "content://source", null, id, status = status, session = 7, queueOrder = order, progress = progress)
    @Test fun queueRespectsOrderAndReservationsIncludingCleanup() {
        val rows = listOf(row("later", order = 20), row("first", order = 10), row("paused", "paused"), row("done", "complete"))
        assertEquals(listOf("first"), queueCandidates(rows, setOf("cleaning-up"), 2).map { it.id })
        assertTrue(queueCandidates(rows, setOf("cleaning-up", "reserved"), 2).isEmpty())
        assertEquals(listOf("first", "later"), queueCandidates(rows, emptySet(), 3).map { it.id })
    }
    @Test fun allFiltersCombineRatherThanReplaceEachOther() {
        val photo = Node(name = "عکس", mime = "image/jpeg", size = 2000, modified = 10_000_000, favorite = true)
        val filter = BrowseFilter(type = "images", days = 7, minBytes = 1000, maxBytes = 3000, favorites = true, offline = true)
        assertTrue(filter.matches(photo, setOf(photo.id), 10_000_001))
        assertFalse(filter.matches(photo, emptySet(), 10_000_001))
        assertFalse(filter.matches(photo.copy(favorite = false), setOf(photo.id), 10_000_001))
        assertFalse(filter.matches(photo.copy(size = 4000), setOf(photo.id), 10_000_001))
        assertFalse(filter.matches(photo, setOf(photo.id), 10_000_000 + 8 * 86_400_000L))
    }
    @Test fun folderPinIncludesVisibleNestedAndEmptyFoldersOnly() {
        val root = Node(name = "root", folder = true)
        val empty = Node(name = "empty", folder = true, parent = root.id)
        val file = Node(name = "photo", parent = empty.id)
        val trash = Node(name = "trash", folder = true, parent = root.id, trashed = true)
        val hidden = Node(name = "hidden", parent = trash.id)
        val elsewhere = Node(name = "other")
        assertEquals(setOf(root.id, empty.id, file.id), visibleDescendants(listOf(root, empty, file, trash, hidden, elsewhere), root.id).map { it.id }.toSet())
    }
    @Test fun overlappingPinsRetainFilesCoveredByAnotherPin() {
        val folder = Node(name = "folder", folder = true); val file = Node(name = "file", parent = folder.id)
        val pins = listOf(OfflinePin(folder.id, true, 7), OfflinePin(file.id, false, 7))
        assertTrue(file.id in coveredOfflineIds(listOf(folder, file), pins.drop(1)))
        assertEquals(setOf(folder.id, file.id), coveredOfflineIds(listOf(folder, file), pins))
    }
    @Test fun startupCleanupTargetsOnlyStoppedPendingSendsOfThisSession() {
        val paused = row("paused", "paused"); val cancelled = row("cancel", "cancelled")
        val full = row("full", "paused", progress = 100)
        val old = row("old", "paused").copy(session = 6)
        val captions = stoppedCaptions(listOf(paused, cancelled, full, old, row("active", "running")), 7)
        assertEquals(setOf("ABRGRAM_FILE_paused", "ABRGRAM_FILE_cancel"), captions)
        assertTrue(shouldRemovePendingUpload("ABRGRAM_FILE_paused", true, captions))
        assertFalse(shouldRemovePendingUpload("ABRGRAM_FILE_paused", false, captions))
        assertFalse(shouldRemovePendingUpload("unrelated", true, captions))
    }
    @Test fun bulkStopDoesNotCancelAFileThatEnteredPublicationAfterSnapshot() {
        val before = listOf(row("racing", "running", progress = 90), row("paused", "running", progress = 40))
        val after = listOf(row("racing", "running", progress = 100), row("paused", "paused", progress = 40))
        assertEquals(setOf("paused"), transitionedStopIds(before, after, "paused", 7))
    }

}
