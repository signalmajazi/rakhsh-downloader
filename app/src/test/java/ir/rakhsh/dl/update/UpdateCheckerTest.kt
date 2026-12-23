package ir.rakhsh.dl.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun `reads softwareVersion from the JSON-LD block`() {
        val html = """
            <script type="application/ld+json">[{"@type":"SoftwareApplication",
            "name":"رخش - دانلود منیجر","softwareVersion":"1.7.9","fileSize":2736}]</script>
        """.trimIndent()
        assertEquals("1.7.9", UpdateChecker.parseVersion(html))
    }

    @Test
    fun `falls back to the visible Persian version line`() {
        val html = "<div>نسخه: ۱.۸.۰</div>"
        assertEquals("1.8.0", UpdateChecker.parseVersion(html))
    }

    @Test
    fun `prefers metadata over the visible line`() {
        val html = """
            <script type="application/ld+json">{"softwareVersion":"1.9.2"}</script>
            <span>نسخه: ۱.۷.۰</span>
        """.trimIndent()
        assertEquals("1.9.2", UpdateChecker.parseVersion(html))
    }

    @Test
    fun `returns null when the page carries no version`() {
        assertNull(UpdateChecker.parseVersion("<html><body>not found</body></html>"))
    }

    @Test
    fun `numeric comparison treats 1_8_0 as newer than 1_7_9`() {
        assertTrue(Version.compare("1.8.0", "1.7.9") > 0)
        assertTrue(Version.compare("1.7.10", "1.7.9") > 0)
        assertEquals(0, Version.compare("1.7.9", "1.7.9"))
        assertTrue(Version.compare("1.7.9", "1.8.0") < 0)
    }

    @Test
    fun `leading v and pre-release suffix are ignored`() {
        assertEquals(0, Version.compare("v1.8.0", "1.8.0"))
        assertEquals(0, Version.compare("1.8.0-beta1", "1.8.0"))
        assertTrue(Version.compare("1.8.1", "1.8.0") > 0)
    }
}
