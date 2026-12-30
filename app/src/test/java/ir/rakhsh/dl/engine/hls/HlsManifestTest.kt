package ir.rakhsh.dl.engine.hls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HlsManifestTest {

    @Test
    fun `media playlist yields segments in order`() {
        val text = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:10
            #EXTINF:9.0,
            seg0.ts
            #EXTINF:9.0,
            seg1.ts
            #EXT-X-ENDLIST
        """.trimIndent()

        val playlist = HlsManifest.parse(text, "https://cdn.example.com/video/index.m3u8")

        assertEquals(2, playlist.segments.size)
        assertEquals("https://cdn.example.com/video/seg0.ts", playlist.segments[0].url)
        assertEquals("https://cdn.example.com/video/seg1.ts", playlist.segments[1].url)
        assertEquals(0, playlist.segments[0].sequence)
        assertEquals(1, playlist.segments[1].sequence)
    }

    @Test
    fun `master playlist picks the highest bandwidth variant`() {
        val text = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000
            low/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2400000
            high/index.m3u8
        """.trimIndent()

        val playlist = HlsManifest.parse(text, "https://cdn.example.com/master.m3u8")

        assertEquals("https://cdn.example.com/high/index.m3u8", playlist.variantUrl)
        assertTrue(playlist.segments.isEmpty())
    }

    @Test
    fun `height cap picks the largest rendition that fits`() {
        val text = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360
            360/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080
            1080/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2400000,RESOLUTION=1280x720
            720/index.m3u8
        """.trimIndent()
        val base = "https://cdn.example.com/master.m3u8"

        assertEquals(3, HlsManifest.variants(text, base).size)
        assertEquals(
            "https://cdn.example.com/720/index.m3u8",
            HlsManifest.parse(text, base, maxHeight = 720).variantUrl,
        )
        assertEquals(
            "https://cdn.example.com/360/index.m3u8",
            HlsManifest.parse(text, base, maxHeight = 480).variantUrl,
        )
        // Everything is taller than the cap: fall back to the smallest one available.
        assertEquals(
            "https://cdn.example.com/360/index.m3u8",
            HlsManifest.parse(text, base, maxHeight = 240).variantUrl,
        )
    }

    @Test
    fun `media sequence shifts the numbering`() {
        val text = """
            #EXTM3U
            #EXT-X-MEDIA-SEQUENCE:42
            #EXTINF:4.0,
            a.ts
        """.trimIndent()

        val playlist = HlsManifest.parse(text, "https://cdn.example.com/x.m3u8")
        assertEquals(42, playlist.segments.single().sequence)
    }

    @Test
    fun `absolute segment urls are kept untouched`() {
        val text = """
            #EXTM3U
            #EXTINF:4.0,
            https://other.example.com/a.ts
        """.trimIndent()

        val playlist = HlsManifest.parse(text, "https://cdn.example.com/x.m3u8")
        assertEquals("https://other.example.com/a.ts", playlist.segments.single().url)
    }

    @Test
    fun `aes key is attached to following segments`() {
        val text = """
            #EXTM3U
            #EXT-X-KEY:METHOD=AES-128,URI="key.bin"
            #EXTINF:4.0,
            a.ts
        """.trimIndent()

        val key = HlsManifest.parse(text, "https://cdn.example.com/x.m3u8").segments.single().key
        assertNotNull(key)
        assertEquals("https://cdn.example.com/key.bin", key!!.uri)
    }

    @Test
    fun `hls detection ignores query strings`() {
        assertTrue(HlsManifest.isHls("https://a.com/live/index.m3u8?token=1"))
        assertTrue(!HlsManifest.isHls("https://a.com/file.mp4"))
    }
}
