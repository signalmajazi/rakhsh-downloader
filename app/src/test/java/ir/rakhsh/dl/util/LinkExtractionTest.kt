package ir.rakhsh.dl.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkExtractionTest {

    @Test
    fun `a page link shared with a caption is found`() {
        assertEquals(
            listOf("https://eitaa.com/joinchat/123"),
            extractSharedLinks("این فایل رو دانلود کن https://eitaa.com/joinchat/123 ممنون"),
        )
    }

    @Test
    fun `an open-with uri is the link itself`() {
        assertEquals(
            listOf("https://cdn.example.com/video.mp4?token=abc"),
            extractSharedLinks("https://cdn.example.com/video.mp4?token=abc"),
        )
    }

    @Test
    fun `trailing punctuation is not part of the link`() {
        assertEquals(
            listOf("https://example.com/file.zip"),
            extractSharedLinks("(https://example.com/file.zip)."),
        )
    }

    @Test
    fun `magnet links are kept and ordered with page links`() {
        val text = "magnet:?xt=urn:btih:abcdef0123456789&dn=file " +
            "more at https://example.com/page"
        val links = extractSharedLinks(text)
        assertEquals(2, links.size)
        assertTrue(links[0].startsWith("magnet:?xt=urn:btih:abcdef0123456789"))
        assertEquals("https://example.com/page", links[1])
    }

    @Test
    fun `plain text with no link yields nothing`() {
        assertTrue(extractSharedLinks("سلام، این یک متن بدون لینک است").isEmpty())
        assertTrue(extractSharedLinks(null).isEmpty())
    }

    @Test
    fun `every link in a shared list is found once, in order`() {
        val text = "https://a.example/1.mp4\nhttps://b.example/2.mp4 https://a.example/1.mp4"
        assertEquals(
            listOf("https://a.example/1.mp4", "https://b.example/2.mp4"),
            extractSharedLinks(text),
        )
    }
}
