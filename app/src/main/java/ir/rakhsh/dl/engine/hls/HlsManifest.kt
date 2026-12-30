package ir.rakhsh.dl.engine.hls

import java.net.URI

data class HlsSegment(
    val url: String,
    val sequence: Int,
    val key: HlsKey? = null,
)

data class HlsKey(
    val method: String,
    val uri: String,
    val iv: ByteArray? = null,
)

data class HlsPlaylist(
    val segments: List<HlsSegment>,
    val variantUrl: String? = null,
)

/** One rendition listed in a master playlist. [height] is 0 when the label omits it. */
data class HlsVariant(
    val url: String,
    val bandwidth: Int,
    val height: Int,
)

/**
 * Minimal M3U8 reader: enough for the playlists real sites serve, without a media stack.
 *
 * Supports master playlists (highest bandwidth by default, or a height cap), relative URIs,
 * byte ranges being ignored (segments are fetched whole) and AES-128 keys.
 */
object HlsManifest {

    fun isHls(url: String): Boolean {
        val path = url.substringBefore('#').substringBefore('?').lowercase()
        return path.endsWith(".m3u8")
    }

    fun parse(text: String, baseUrl: String, maxHeight: Int = 0): HlsPlaylist {
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.firstOrNull()?.startsWith("#EXTM3U") != true) {
            throw IllegalArgumentException("Not an M3U8 playlist")
        }

        if (lines.any { it.startsWith("#EXT-X-STREAM-INF") }) {
            return HlsPlaylist(segments = emptyList(), variantUrl = bestVariant(lines, baseUrl, maxHeight))
        }

        val segments = ArrayList<HlsSegment>()
        var sequence = 0
        var mediaSequence = 0
        var pendingKey: HlsKey? = null

        lines.forEach { line ->
            when {
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") ->
                    mediaSequence = line.substringAfter(':').trim().toIntOrNull() ?: 0

                line.startsWith("#EXT-X-KEY:") -> pendingKey = parseKey(line, baseUrl)

                line.startsWith("#EXT-X-ENDLIST") || line.startsWith("#EXT-X-DISCONTINUITY") -> Unit

                line.startsWith("#") -> Unit

                else -> {
                    segments += HlsSegment(
                        url = resolve(baseUrl, line),
                        sequence = mediaSequence + sequence,
                        key = pendingKey,
                    )
                    sequence++
                }
            }
        }

        if (segments.isEmpty()) throw IllegalArgumentException("The playlist has no segments")
        return HlsPlaylist(segments = segments)
    }

    /** Lists every rendition named by a master playlist, in file order. */
    fun variants(text: String, baseUrl: String): List<HlsVariant> {
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val result = ArrayList<HlsVariant>()
        lines.forEachIndexed { index, line ->
            if (!line.startsWith("#EXT-X-STREAM-INF")) return@forEachIndexed
            val bandwidth = Regex("""BANDWIDTH=(\d+)""").find(line)?.groupValues?.get(1)
                ?.toIntOrNull() ?: 0
            val height = Regex("""RESOLUTION=\d+x(\d+)""").find(line)?.groupValues?.get(1)
                ?.toIntOrNull() ?: 0
            val next = lines.drop(index + 1).firstOrNull { !it.startsWith("#") } ?: return@forEachIndexed
            result += HlsVariant(resolve(baseUrl, next), bandwidth, height)
        }
        return result
    }

    /**
     * Picks a variant: with [maxHeight] set, the largest one that still fits under it (or the
     * smallest available when all are taller); otherwise the highest bandwidth.
     */
    private fun bestVariant(lines: List<String>, baseUrl: String, maxHeight: Int): String {
        val all = variants(lines.joinToString("\n"), baseUrl)
        if (all.isEmpty()) throw IllegalArgumentException("No playable variant in the master playlist")

        if (maxHeight > 0) {
            val sized = all.filter { it.height > 0 }
            if (sized.isNotEmpty()) {
                val fitting = sized.filter { it.height <= maxHeight }
                if (fitting.isNotEmpty()) {
                    return fitting.maxByOrNull { it.height }!!.url
                }
                return sized.minByOrNull { it.height }!!.url
            }
        }

        return all.maxByOrNull { it.bandwidth }!!.url
    }

    private fun parseKey(line: String, baseUrl: String): HlsKey? {
        val method = Regex("""METHOD=([A-Z0-9-]+)""").find(line)?.groupValues?.get(1) ?: return null
        if (method.equals("NONE", ignoreCase = true)) return null

        val uri = Regex("URI=\"([^\"]+)\"")
            .find(line)?.groupValues?.get(1) ?: return null
        val iv = Regex("""IV=0[xX]([0-9a-fA-F]+)""").find(line)?.groupValues?.get(1)
            ?.let(::hexToBytes)

        return HlsKey(method = method.uppercase(), uri = resolve(baseUrl, uri), iv = iv)
    }

    private fun resolve(baseUrl: String, reference: String): String =
        runCatching { URI(baseUrl).resolve(reference).toString() }.getOrDefault(reference)

    private fun hexToBytes(hex: String): ByteArray {
        val clean = if (hex.length % 2 == 0) hex else "0$hex"
        return ByteArray(clean.length / 2) { index ->
            clean.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }
}
