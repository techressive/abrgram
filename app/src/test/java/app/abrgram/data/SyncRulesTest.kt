package app.abrgram.data

import org.junit.Assert.*
import org.junit.Test

class SyncRulesTest {
    @Test fun defaultsAreStableAndRespectUserChoices() {
        val first = DefaultFolders.pending(emptyList(), 1)
        assertEquals(listOf("عکس ها", "ویدیو ها", "فایل ها"), first.map { it.node!!.name })
        assertEquals(first.map { it.id }, DefaultFolders.pending(emptyList(), 2).map { it.id })
        val nodes = first.map { it.node!! }
        assertTrue(DefaultFolders.pending(nodes).isEmpty())
        assertTrue(DefaultFolders.pending(nodes.map { it.copy(name = "renamed", trashed = true) }).isEmpty())
    }
    @Test fun existingNamesArePreserved() {
        val existing = Node(id = "existing", name = "عکس‌ها", folder = true)
        assertEquals(2, DefaultFolders.pending(listOf(existing)).size)
        assertEquals(2, DefaultFolders.pending(listOf(existing.copy(folder = false, name = "عکس ها"))).size)
    }
    @Test fun serverCursorsRemainValidAndAdvance() {
        assertEquals(3L shl 20, olderHistoryCursor(4L shl 20))
        assertEquals(4L shl 20, olderHistoryCursor((4L shl 20) + 1))
        assertNull(olderHistoryCursor(1L shl 20))
        assertNull(olderHistoryCursor(0))
    }
    @Test fun pendingMessagesCannotEnterJournal() {
        assertTrue(confirmedHistoryMessage(4L shl 20, false))
        assertFalse(confirmedHistoryMessage(4L shl 20, true))
        assertFalse(confirmedHistoryMessage((4L shl 20) + 1, false))
        assertFalse(confirmedHistoryMessage(-1, false))
    }
    @Test fun floodWaitUsesServerDelay() {
        assertEquals(120L, retryAfterSeconds("Too Many Requests: retry after 120"))
        assertEquals(40L, retryAfterSeconds("FLOOD_WAIT_40"))
        assertNull(retryAfterSeconds("unavailable"))
    }
}
