package ir.rakhsh.dl.torrent

import java.net.URLDecoder

/** One file inside a torrent; [offset] is its start inside the concatenated piece stream. */
data class TorrentFile(
    val index: Int,
    val path: String,
    val length: Long,
    val offset: Long,
)

/**
 * Parsed torrent metadata (the "info" dictionary plus tracker tiers).
 * The info hash is always SHA-1 over the exact bencoded info bytes, as the protocol requires.
 */
data class TorrentMeta(
    val infoHash: ByteArray,
    val name: String,
    val pieceLength: Int,
    val pieceHashes: List<ByteArray>,
    val files: List<TorrentFile>,
    val totalLength: Long,
    val trackers: List<List<String>>,
    val isPrivate: Boolean = false,
) {
    val infoHashHex: String get() = Bencode.hex(infoHash)
    val pieceCount: Int get() = pieceHashes.size

    fun pieceSize(index: Int): Int {
        val start = index.toLong() * pieceLength
        return minOf(pieceLength.toLong(), totalLength - start).toInt().coerceAtLeast(0)
    }

    /** Flat list of trackers, best tier first. */
    fun flatTrackers(): List<String> = trackers.flatten().filter {
        it.startsWith("http://", true) || it.startsWith("https://", true) || it.startsWith("udp://", true)
    }.distinct()

    override fun equals(other: Any?): Boolean =
        other is TorrentMeta && infoHash.contentEquals(other.infoHash)

    override fun hashCode(): Int = infoHash.contentHashCode()
}

/** What a magnet link tells us before any peer hands over the metadata dictionary. */
data class MagnetInfo(
    val infoHash: ByteArray,
    val displayName: String,
    val trackers: List<List<String>>,
) {
    val infoHashHex: String get() = Bencode.hex(infoHash)
}

object TorrentMetaParser {

    private const val MAX_FILES = 20_000

    fun parse(data: ByteArray): TorrentMeta {
        val reader = BencodeReader(data)
        if (reader.peek() != 'd'.code) throw IllegalArgumentException("Not a torrent file")
        reader.pos++
        var infoRaw: ByteArray? = null
        val top = HashMap<String, Any?>()
        while (!reader.expectEnd()) {
            if (reader.peek() == -1) throw IllegalArgumentException("Truncated torrent file")
            val key = String(reader.readBytes(), Charsets.ISO_8859_1)
            if (key == "info") {
                val start = reader.pos
                val value = reader.readValue()
                infoRaw = data.copyOfRange(start, reader.pos)
                top[key] = value
            } else {
                top[key] = reader.readValue()
            }
        }
        val raw = infoRaw ?: throw IllegalArgumentException("Torrent has no info dictionary")
        val tiers = parseTrackers(top)
        return fromInfo(raw, tiers)
    }

    /** Builds metadata from the raw bencoded info dictionary and tracker tiers. */
    fun fromInfo(infoRaw: ByteArray, trackers: List<List<String>>): TorrentMeta {
        val info = Bencode.decode(infoRaw) as? Map<*, *>
            ?: throw IllegalArgumentException("Bad info dictionary")
        val hash = Bencode.sha1(infoRaw)

        val nameBytes = (info["name.utf-8"] as? ByteArray) ?: (info["name"] as? ByteArray)
        val rawName = nameBytes?.toString(Charsets.UTF_8).orEmpty()
        val name = safeName(rawName)

        val pieceLengthRaw = info["piece length"] as? Long ?: 0L
        if (pieceLengthRaw <= 0L || pieceLengthRaw > 64L * 1024L * 1024L) {
            throw IllegalArgumentException("Bad piece length")
        }
        val pieceLength = pieceLengthRaw.toInt()
        val pieces = info["pieces"] as? ByteArray ?: throw IllegalArgumentException("No pieces")
        val hashes = ArrayList<ByteArray>(pieces.size / 20)
        var i = 0
        while (i + 20 <= pieces.size) {
            hashes.add(pieces.copyOfRange(i, i + 20))
            i += 20
        }

        val files = ArrayList<TorrentFile>()
        val singleLength = info["length"] as? Long
        if (singleLength != null) {
            files.add(TorrentFile(0, name, singleLength.coerceAtLeast(0L), 0))
        } else {
            val list = info["files"] as? List<*> ?: throw IllegalArgumentException("No files")
            if (list.size > MAX_FILES) throw IllegalArgumentException("Too many files")
            var offset = 0L
            var index = 0
            for (entry in list) {
                val map = entry as? Map<*, *> ?: continue
                val length = (map["length"] as? Long ?: 0L).coerceAtLeast(0L)
                val pathList = ((map["path.utf-8"] as? List<*>) ?: (map["path"] as? List<*>)).orEmpty()
                val rawPath = pathList.mapNotNull { (it as? ByteArray)?.toString(Charsets.UTF_8) }
                    .joinToString("/")
                val path = safeRelativePath(rawPath, index)
                files.add(TorrentFile(index, path, length, offset))
                offset += length
                index++
            }
            if (files.isEmpty()) throw IllegalArgumentException("Empty file list")
        }
        val total = files.sumOf { it.length }
        val private = (info["private"] as? Long) == 1L
        return TorrentMeta(
            infoHash = hash,
            name = name,
            pieceLength = pieceLength,
            pieceHashes = hashes,
            files = files,
            totalLength = total,
            trackers = trackers,
            isPrivate = private,
        )
    }

    fun parseMagnet(link: String): MagnetInfo? {
        val trimmed = link.trim()
        if (!trimmed.startsWith("magnet:?", true)) return null
        val query = trimmed.substringAfter('?', "")
        var hash: ByteArray? = null
        var name = ""
        val trackers = ArrayList<String>()
        for (part in query.split('&')) {
            if (part.isEmpty()) continue
            val key = part.substringBefore('=').lowercase()
            val rawValue = part.substringAfter('=', "")
            val value = runCatching { URLDecoder.decode(rawValue, "UTF-8") }.getOrDefault(rawValue)
            when (key) {
                "xt" -> if (value.startsWith("urn:btih:", true)) {
                    val token = value.substringAfterLast(':')
                    hash = if (token.length == 40) {
                        Bencode.fromHex(token)
                    } else if (token.length == 32) {
                        Bencode.fromBase32(token)
                    } else {
                        null
                    }
                }
                "dn" -> if (name.isEmpty()) name = value
                "tr" -> if (value.isNotBlank() && key != "tr.0") trackers.add(value)
            }
        }
        val infoHash = hash ?: return null
        if (infoHash.size != 20) return null
        val tiers = if (trackers.isEmpty()) emptyList() else listOf(trackers.distinct())
        return MagnetInfo(infoHash, name, tiers)
    }

    private fun parseTrackers(top: Map<String, Any?>): List<List<String>> {
        val tiers = ArrayList<List<String>>()
        val announceList = top["announce-list"] as? List<*>
        if (announceList != null) {
            for (tier in announceList) {
                val row = (tier as? List<*>)?.mapNotNull {
                    (it as? ByteArray)?.toString(Charsets.UTF_8)?.trim()?.takeIf { url -> url.isNotEmpty() }
                }.orEmpty()
                if (row.isNotEmpty()) tiers.add(row)
            }
        }
        if (tiers.isEmpty()) {
            val single = (top["announce"] as? ByteArray)?.toString(Charsets.UTF_8)?.trim()
            if (!single.isNullOrEmpty()) tiers.add(listOf(single))
        }
        return tiers
    }

    private fun safeName(raw: String): String {
        val cleaned = raw.replace('/', '_').replace('\\', '_').replace("\u0000", "")
            .trim().trim('.')
        return cleaned.ifBlank { "torrent" }.take(120)
    }

    private fun safeRelativePath(raw: String, index: Int): String {
        val parts = raw.replace('\\', '/').split('/')
            .map { it.replace("\u0000", "").trim() }
            .filter { it.isNotEmpty() && it != "." && it != ".." }
        return if (parts.isEmpty()) "file-$index" else parts.joinToString("/")
    }
}
