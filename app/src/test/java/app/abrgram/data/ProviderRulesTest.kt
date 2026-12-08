package app.abrgram.data

import app.abrgram.provider.*
import org.junit.Assert.*
import org.junit.Test
import java.io.FileNotFoundException
import java.util.UUID

class ProviderRulesTest {
    @Test fun documentIdsAreScopedToTheAccountGeneration() {
        val uuid = UUID.randomUUID().toString(); val id = DocumentId(7, uuid).toString()
        assertEquals(uuid, DocumentId.parse(id, 7).key)
        assertThrows(FileNotFoundException::class.java) { DocumentId.parse(id, 8) }
        assertThrows(FileNotFoundException::class.java) { DocumentId.parse("7:../secret", 7) }
        assertThrows(FileNotFoundException::class.java) { DocumentId.parse("7:1-1-1-1-1", 7) }
        assertEquals("root", DocumentId.parse("7:root", 7).key)
    }
    @Test fun traversalAndInvalidNamesAreRejected() {
        for(name in listOf("..", ".", "../a", "a/b", "a\\b", "\u0000file", " ", "ع".repeat(128))) {
            assertThrows(IllegalArgumentException::class.java) { safeDocumentName(name) }
        }
        assertEquals("قرارداد.pdf", safeDocumentName(" قرارداد.pdf "))
    }
    @Test fun saveAsKeepsBothFilesWithPersianNormalizationAndExtension() {
        assertEquals("کتاب (2).pdf", uniqueDocumentName("کتاب.pdf", listOf("كتاب.pdf")))
        assertEquals("photo (3).jpg", uniqueDocumentName("photo.jpg", listOf("photo.jpg", "photo (2).jpg")))
    }
    @Test fun collisionSuffixStillFitsUtf8FilesystemLimit() {
        val name = "ع".repeat(123) + ".jpg"
        val candidate = uniqueDocumentName(name, listOf(name))
        assertTrue(candidate.endsWith(" (2).jpg"))
        assertTrue(candidate.toByteArray().size <= 255)
    }
    @Test fun saveCloseKeepsClaimThroughQueueTransitionAndRejectsStaleReopen() {
        val writes = DraftWrites(); var status = "draft"
        val first = writes.claim("doc") { status == "draft" }!!
        assertNull(writes.claim("doc") { status == "draft" })
        status = "queued" // persisted by close callback before it releases the claim
        first.close()
        assertNull(writes.claim("doc") { status == "draft" })
    }
    @Test fun oldCloseCallbackCannotReleaseANewerWriterClaim() {
        val writes = DraftWrites()
        val old = writes.claim("doc") { true }!!; old.close()
        val next = writes.claim("doc") { true }!!
        old.close(); assertNull(writes.claim("doc") { true })
        next.close(); assertNotNull(writes.claim("doc") { true })
    }

}
