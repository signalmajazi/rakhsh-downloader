package ir.rakhsh.dl.ui.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserLinksTest {

    @Test
    fun `stream manifests win over plain video`() {
        assertEquals(LinkKind.HLS, classifyLink("https://cdn.example.com/live/index.m3u8?token=1"))
        assertEquals(LinkKind.DASH, classifyLink("https://cdn.example.com/movie/manifest.mpd"))
    }

    @Test
    fun `media and archives are classified by extension`() {
        assertEquals(LinkKind.VIDEO, classifyLink("https://a.com/v.mp4"))
        assertEquals(LinkKind.AUDIO, classifyLink("https://a.com/song.mp3"))
        assertEquals(LinkKind.IMAGE, classifyLink("https://a.com/pic.jpg"))
        assertEquals(LinkKind.ARCHIVE, classifyLink("https://a.com/pack.7z"))
        assertEquals(LinkKind.APP, classifyLink("https://a.com/app.apk"))
        assertEquals(LinkKind.DOCUMENT, classifyLink("https://a.com/book.pdf"))
    }

    @Test
    fun `pages and other schemes are ignored`() {
        assertNull(classifyLink("https://a.com/article.html"))
        assertNull(classifyLink("https://a.com/"))
        assertNull(classifyLink("ftp://a.com/file.mp4"))
        assertNull(classifyLink("blob:https://a.com/1234"))
    }

    @Test
    fun `file detection survives query strings and fragments`() {
        assertTrue(looksLikeFile("https://a.com/dl/file.zip?sig=abc#page"))
        assertTrue(looksLikeFile("https://a.com/live.m3u8"))
        assertFalse(looksLikeFile("https://a.com/watch?v=1"))
    }

    @Test
    fun `unsafe schemes are refused instead of loaded`() {
        assertFalse(isSafeBrowserUrl("file:///sdcard/secret.txt"))
        assertFalse(isSafeBrowserUrl("content://com.android.providers/1"))
        assertFalse(isSafeBrowserUrl("javascript:alert(1)"))
        assertFalse(isSafeBrowserUrl("data:text/html,<b>x</b>"))
        assertFalse(isSafeBrowserUrl("intent://scan/#Intent;scheme=zxing;end"))
        assertFalse(isSafeBrowserUrl("about:blank"))
        assertTrue(isSafeBrowserUrl("https://example.com/page"))
        assertTrue(isSafeBrowserUrl("  HTTP://EXAMPLE.COM/"))
        assertTrue(isSafeBrowserUrl("Http://example.com"))
    }

    @Test
    fun `scheme parsing ignores leading space and controls`() {
        assertEquals("https", urlScheme("https://example.com"))
        assertEquals("javascript", urlScheme("\u0000 javascript:alert(1)"))
        assertTrue(isBlockedUrlScheme("\u0000 javascript:alert(1)"))
        assertTrue(isBlockedUrlScheme("FILE:///etc/hosts"))
        assertTrue(isBlockedUrlScheme("data:text/html,x"))
        assertNull(urlScheme("example.com/no-scheme"))
        assertNull(urlScheme(":missing"))
        assertNull(urlScheme("1http://example.com"))
    }

    @Test
    fun `address bar never turns local schemes into pages or searches`() {
        assertNull(normalizeUrl("file:///etc/passwd"))
        assertNull(normalizeUrl("file:///sdcard/a.mp4"))
        assertNull(normalizeUrl("javascript:alert(1)"))
        assertNull(normalizeUrl("JAVASCRIPT:alert(1)"))
        assertNull(normalizeUrl("about:blank"))
        assertNull(normalizeUrl("data:text/html,hi"))
        assertEquals("https://example.com", normalizeUrl("example.com"))
        assertEquals("https://example.com/a b", normalizeUrl("https://example.com/a b"))
        assertTrue(normalizeUrl("hello world")!!.startsWith("https://www.google.com/search?q="))
    }

    @Test
    fun `file detection accepts only web links`() {
        assertFalse(looksLikeFile("file:///sdcard/movie.mp4"))
        assertFalse(looksLikeFile("content://media/external/images/1.jpg"))
        assertFalse(looksLikeFile("ftp://a.com/file.zip"))
        assertTrue(looksLikeFile("https://a.com/file.zip"))
    }

    @Test
    fun `the detected name is the decoded last segment`() {
        val link = DetectedLink("https://a.com/videos/%D9%81%DB%8C%D9%84%D9%85.mp4?x=1", LinkKind.VIDEO)
        assertEquals("فیلم.mp4", link.name)
    }
}
