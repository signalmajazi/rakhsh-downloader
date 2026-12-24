package ir.rakhsh.dl.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FolderDocumentIdTest {

    @Test
    fun `a Download sub-folder keeps its own path`() {
        assertEquals("primary:Download/Rakhsh", folderDocumentId("Download/Rakhsh"))
        assertEquals("primary:Download/Rakhsh/Video", folderDocumentId("Download/Rakhsh/Video"))
    }

    @Test
    fun `trailing slashes from MediaStore are trimmed`() {
        assertEquals("primary:Download/Rakhsh", folderDocumentId("Download/Rakhsh/"))
    }

    @Test
    fun `an unrelated folder is placed under Download`() {
        assertEquals("primary:Download/Books", folderDocumentId("Books"))
    }

    @Test
    fun `an empty path has no document id`() {
        assertNull(folderDocumentId(""))
        assertNull(folderDocumentId("   "))
    }

    @Test
    fun `a folder on a removable volume keeps that volume`() {
        assertEquals(
            "1AEF-3C04:Download/Rakhsh",
            folderDocumentId("Download/Rakhsh", "1AEF-3C04"),
        )
    }

    @Test
    fun `parent steps one folder up`() {
        assertEquals("primary:Download/Rakhsh", parentDocumentId("primary:Download/Rakhsh/Video"))
        assertEquals("primary:Download", parentDocumentId("primary:Download/Rakhsh"))
    }

    @Test
    fun `parent of a volume folder stays on the volume`() {
        assertEquals("primary:", parentDocumentId("primary:Download"))
        assertEquals("primary:", parentDocumentId("primary:"))
    }
}
