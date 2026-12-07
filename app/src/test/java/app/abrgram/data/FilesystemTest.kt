package app.abrgram.data

import org.junit.Assert.*
import org.junit.Test

class FilesystemTest {
    private fun create(node: Node) = Operation(kind = "create", target = node.id, node = node)
    @Test fun normalizesPersianVariantsAndDigits() {
        assertEquals(normalized("کتاب‌های من"), normalized("كتابهاي من"))
        assertEquals("+989123456789", latinDigits("+۹۸۹۱۲۳۴۵۶۷۸۹"))
        assertEquals("123", latinDigits("١٢٣"))
    }
    @Test fun envelopeRoundTripAndTamperDetection() {
        val op = create(Node(name = "گزارش.pdf"))
        val encoded = Envelope.encode(op)
        assertEquals(op, Envelope.decode(encoded))
        assertThrows(IllegalArgumentException::class.java) { Envelope.decode(encoded.replace("گزارش", "تغییر")) }
    }
    @Test fun recoversNestedFoldersIncludingEmptyFoldersAndOriginalContent() {
        val root = Node(name = "شخصی", folder = true)
        val empty = Node(name = "خالی", folder = true, parent = root.id)
        val file = Node(name = "a.pdf", parent = empty.id, size = 123, messageId = 42, checksum = "original")
        val events = listOf(3L to create(file), 1L to create(root), 2L to create(empty))
        val (fs, rejected) = Filesystem.replay(events)
        assertEquals(0, rejected)
        assertEquals(listOf(root, empty, file), fs.nodes)
    }
    @Test fun rejectsCyclesAndDuplicatePersianNames() {
        val fs = Filesystem()
        val root = Node(name = "کتاب", folder = true)
        val child = Node(name = "فرزند", parent = root.id, folder = true)
        fs.apply(create(root)); fs.apply(create(child))
        assertThrows(IllegalArgumentException::class.java) { fs.apply(Operation(kind = "move", target = root.id, parent = child.id)) }
        assertThrows(IllegalArgumentException::class.java) { fs.apply(create(Node(name = "كتاب", folder = true))) }
        assertEquals(2, fs.nodes.size)
    }
    @Test fun idempotentReplayAndFieldUpdatesPreserveConcurrentChanges() {
        val node = Node(name = "a")
        val initial = create(node)
        val events = listOf(1L to initial, 2L to initial, 3L to Operation(kind = "rename", target = node.id, text = "b"), 4L to Operation(kind = "favorite", target = node.id, flag = true))
        val (fs, rejected) = Filesystem.replay(events)
        assertEquals(0, rejected); assertEquals(1, fs.nodes.size)
        assertEquals("b", fs.nodes.single().name); assertTrue(fs.nodes.single().favorite)
    }
    @Test fun deletingParentHidesDescendantsAndRestoringRecoversThem() {
        val root = Node(name = "folder", folder = true)
        val child = Node(name = "file", parent = root.id)
        val fs = Filesystem(); fs.apply(create(root)); fs.apply(create(child))
        fs.apply(Operation(kind = "trash", target = root.id))
        assertTrue(fs.hidden(child))
        fs.apply(Operation(kind = "restore", target = root.id))
        assertFalse(fs.hidden(child))
    }
    @Test fun concurrentNameCollisionDoesNotEraseFirstCommittedNode() {
        val first = Node(name = "file.txt")
        val second = Node(name = "file.txt")
        val (fs, rejected) = Filesystem.replay(listOf(20L to create(second), 10L to create(first)))
        assertEquals(1, rejected); assertEquals(first, fs.nodes.single())
    }
    @Test fun renameMoveFavoriteAndCopyNeverChangeContentReference() {
        val folder = Node(name = "folder", folder = true)
        val file = Node(name = "file.txt", messageId = 500, checksum = "abc", size = 99)
        val fs = Filesystem(); fs.apply(create(folder)); fs.apply(create(file))
        fs.apply(Operation(kind = "rename", target = file.id, text = "new.txt"))
        fs.apply(Operation(kind = "move", target = file.id, parent = folder.id))
        fs.apply(Operation(kind = "favorite", target = file.id, flag = true))
        val changed = fs.nodes.first { it.id == file.id }
        val copy = changed.copy(id = "copy", parent = null)
        fs.apply(create(copy))
        assertEquals(500L, changed.messageId); assertEquals(file.checksum, changed.checksum)
        assertEquals(changed.messageId, fs.nodes.last().messageId)
    }
    @Test fun invalidNamesAndNonFolderParentsRejected() {
        val fs = Filesystem(); val file = Node(name = "file"); fs.apply(create(file))
        listOf("", "../bad", "x\\y", "a\n").forEach { name -> assertThrows(IllegalArgumentException::class.java) { fs.apply(create(Node(name = name))) } }
        assertThrows(IllegalArgumentException::class.java) { fs.apply(create(Node(name = "child", parent = file.id))) }
    }
    @Test fun rejectedOperationsNeverCountAsAcceptedUploads() {
        val first = Node(name = "a.txt")
        val rejected = create(Node(name = "a.txt"))
        val (fs, count) = Filesystem.replay(listOf(1L to create(first), 2L to rejected))
        assertEquals(1, count)
        assertFalse(fs.accepted(rejected.id))
    }
    @Test fun rejectsUploadsAndMovesIntoTrashedAncestors() {
        val parent = Node(name = "parent", folder = true)
        val child = Node(name = "child", folder = true, parent = parent.id)
        val file = Node(name = "file")
        val fs = Filesystem(); fs.apply(create(parent)); fs.apply(create(child)); fs.apply(create(file))
        fs.apply(Operation(kind = "trash", target = parent.id))
        assertThrows(IllegalArgumentException::class.java) { fs.apply(create(Node(name = "new", parent = child.id))) }
        assertThrows(IllegalArgumentException::class.java) { fs.apply(Operation(kind = "move", target = file.id, parent = child.id)) }
    }
    @Test fun pathDotNamesAreRejected() {
        listOf(".", "..").forEach { name -> assertThrows(IllegalArgumentException::class.java) { Filesystem().apply(create(Node(name = name))) } }
    }

    @Test fun phoneEntryAcceptsPersianDigitsAndInternationalNumbers() {
        assertEquals("+989123456789", normalizedPhone("۰۹۱۲ ۳۴۵ ۶۷۸۹"))
        assertEquals("+989123456789", normalizedPhone("۰۰۹۸۹۱۲۳۴۵۶۷۸۹"))
        assertEquals("+442079460000", normalizedPhone("+44 (20) 7946-0000"))
        assertThrows(IllegalArgumentException::class.java) { normalizedPhone("invalid") }
    }

}
