package ir.rakhsh.dl.torrent

import java.io.IOException
import java.net.SocketTimeoutException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/**
 * Fetches the raw bencoded info dictionary of a magnet link from peers (BEP 9): ask the
 * tracker for peers, open the metadata extension, request 16 KiB pieces and check that the
 * SHA-1 of the assembled dictionary matches the magnet's info hash.
 */
object MetadataFetcher {

    private const val METADATA_PIECE = 16 * 1024
    private const val MAX_METADATA = 8 * 1024 * 1024

    suspend fun fetch(
        http: OkHttpClient,
        infoHash: ByteArray,
        peerId: ByteArray,
        trackers: List<String>,
    ): ByteArray? = withContext(Dispatchers.IO) {
        val found = ArrayList<PeerAddress>()
        for (tracker in trackers.take(8)) {
            val result = runCatching {
                TrackerClient.announce(
                    client = http,
                    tracker = tracker,
                    infoHash = infoHash,
                    peerId = peerId,
                    left = 1,
                    downloaded = 0,
                    uploaded = 0,
                    event = "started",
                )
            }.getOrNull() ?: continue
            result.peers.forEach { peer ->
                if (found.none { it.key == peer.key }) found.add(peer)
            }
            if (found.size >= 25) break
        }
        for (peer in found.shuffled().take(8)) {
            val raw = runCatching { fetchFromPeer(peer, infoHash, peerId) }.getOrNull()
            if (raw != null) return@withContext raw
        }
        null
    }

    private fun fetchFromPeer(address: PeerAddress, infoHash: ByteArray, peerId: ByteArray): ByteArray? {
        val peer = PeerConnection(address, infoHash, peerId)
        try {
            peer.connect(6000)
            if (!peer.supportsExtended) return null
            peer.sendExtended(0, Bencode.encode(mapOf("m" to mapOf("ut_metadata" to 1L))))

            var metadataSize = 0
            var inFlight = 0
            var pieces: Array<ByteArray?>? = null
            val deadline = System.currentTimeMillis() + 25_000
            while (System.currentTimeMillis() < deadline) {
                val msg = try {
                    peer.read()
                } catch (e: SocketTimeoutException) {
                    continue
                }
                if (msg.id != PeerConnection.ID_EXTENDED || msg.payload.isEmpty()) continue
                val extId = msg.payload[0].toInt() and 0xFF
                val body = msg.payload.copyOfRange(1, msg.payload.size)

                if (extId == 0) {
                    val map = runCatching { Bencode.decode(body) as? Map<*, *> }.getOrNull() ?: continue
                    val m = map["m"] as? Map<*, *> ?: continue
                    val remoteMetaId = (m["ut_metadata"] as? Long)?.toInt() ?: -1
                    val size = (map["metadata_size"] as? Long)?.toInt() ?: 0
                    if (remoteMetaId > 0 && size in 1..MAX_METADATA) {
                        metadataSize = size
                        val count = (size + METADATA_PIECE - 1) / METADATA_PIECE
                        if (inFlight == 0) {
                            pieces = Array(count) { null }
                            inFlight = count
                            for (i in 0 until count) {
                                peer.sendExtended(
                                    1,
                                    Bencode.encode(mapOf("msg_type" to 0L, "piece" to i.toLong())),
                                )
                            }
                        }
                    }
                } else if (extId == 1) {
                    val reader = BencodeReader(body)
                    val dict = runCatching { reader.readValue() as? Map<*, *> }.getOrNull() ?: continue
                    val type = (dict["msg_type"] as? Long)?.toInt() ?: continue
                    if (type != 1) continue
                    val index = (dict["piece"] as? Long)?.toInt() ?: continue
                    val total = (dict["total_size"] as? Long)?.toInt() ?: metadataSize
                    val arr = pieces ?: continue
                    if (total != metadataSize || index !in arr.indices) continue
                    val expected = minOf(METADATA_PIECE, metadataSize - index * METADATA_PIECE)
                    val start = reader.pos
                    if (body.size - start < expected) continue
                    arr[index] = body.copyOfRange(start, start + expected)
                    if (arr.all { it != null }) {
                        val out = ByteArray(metadataSize)
                        var offset = 0
                        for (part in arr) {
                            val bytes = part ?: return null
                            bytes.copyInto(out, offset)
                            offset += bytes.size
                        }
                        return if (Bencode.sha1(out).contentEquals(infoHash)) out else null
                    }
                }
            }
            return null
        } catch (e: IOException) {
            return null
        } finally {
            peer.close()
        }
    }
}
