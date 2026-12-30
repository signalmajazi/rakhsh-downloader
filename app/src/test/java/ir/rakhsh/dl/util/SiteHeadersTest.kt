package ir.rakhsh.dl.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SiteHeadersTest {

    @Test
    fun `lines round-trip into a host rule`() {
        val json = SiteHeaders.fromLines(
            """
            # comment
            Example.COM | Mozilla/5.0 Test | https://example.com/page
            only-ua.test | SomeAgent
            broken line
            """.trimIndent(),
        )
        val first = SiteHeaders.forUrl(json, "https://www.example.com/file.zip")
        assertNull(first) // exact host match only
        val exact = SiteHeaders.forUrl(json, "https://example.com/file.zip")
        assertEquals("Mozilla/5.0 Test", exact?.userAgent)
        assertEquals("https://example.com/page", exact?.referer)
        val uaOnly = SiteHeaders.get(json, "ONLY-UA.TEST")
        assertEquals("SomeAgent", uaOnly?.userAgent)
        assertNull(uaOnly?.referer)
        val back = SiteHeaders.toLines(json)
        assertEquals("example.com | Mozilla/5.0 Test | https://example.com/page\nonly-ua.test | SomeAgent | ", back)
    }

    @Test
    fun `put replaces and blank clears a rule`() {
        val added = SiteHeaders.put("", "site.test", "UA", "https://ref.test")
        assertEquals("https://ref.test", SiteHeaders.get(added, "site.test")?.referer)
        val updated = SiteHeaders.put(added, "site.test", "UA2", null)
        assertEquals("UA2", SiteHeaders.get(updated, "site.test")?.userAgent)
        assertNull(SiteHeaders.get(updated, "site.test")?.referer)
        assertEquals("", SiteHeaders.put(updated, "site.test", "", null))
    }

    @Test
    fun `missing or malformed json is ignored`() {
        assertNull(SiteHeaders.get("not json", "example.com"))
        assertNull(SiteHeaders.forUrl("", "https://example.com/a"))
        assertEquals("", SiteHeaders.toLines("not json"))
    }
}