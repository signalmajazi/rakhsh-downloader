package ir.rakhsh.dl.torrent

import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.URI
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

data class PeerAddress(val address: InetAddress, val port: Int) {
    val key: String get() = "${address.hostAddress}:$port"
}

data class AnnounceResult(val peers: List<PeerAddress>, val intervalSeconds: Int)

/**
 * Minimal tracker client: HTTP/HTTPS trackers (compact and dictionary peer lists) and
 * UDP trackers per BEP 15. A peer list is all the engine needs to start downloading.
 */
object TrackerClient {

    private const val DEFAULT_PORT = 6881

    suspend fun announce(
        client: OkHttpClient,
        tracker: String,
        infoHash: ByteArray,
        peerId: ByteArray,
        left: Long,
        downloaded: Long,
        uploaded: Long,
        event: String? = null,
        port: Int = DEFAULT_PORT,
    ): AnnounceResult = withContext(Dispatchers.IO) {
        if (tracker.startsWith("udp://", ignoreCase = true)) {
            announceUdp(tracker, infoHash, peerId, left, downloaded, uploaded, event, port)
        } else {
            announceHttp(client, tracker, infoHash, peerId, left, downloaded, uploaded, event, port)
        }
    }

    private fun announceHttp(
        client: OkHttpClient,
        tracker: String,
        infoHash: ByteArray,
        peerId: ByteArray,
        left: Long,
        downloaded: Long,
        uploaded: Long,
        event: String?,
        port: Int,
    ): AnnounceResult {
        val separator = if (tracker.contains('?')) '&' else '?'
        val url = buildString {
            append(tracker)
            append(separator)
            append("info_hash=").append(percentEncode(infoHash))
            append("&peer_id=").append(percentEncode(peerId))
            append("&port=").append(port)
            append("&uploaded=").append(uploaded.coerceAtLeast(0))
            append("&downloaded=").append(downloaded.coerceAtLeast(0))
            append("&left=").append(left.coerceAtLeast(0))
            append("&compact=1&numwant=50")
            if (!event.isNullOrEmpty()) append("&event=").append(event)
        }
        val fastClient = client.newBuilder()
            .callTimeout(12, TimeUnit.SECONDS)
            .build()
        val request = Request.Builder().url(url).header("Accept-Encoding", "identity").build()
        fastClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Tracker HTTP ${response.code}")
            val body = response.body?.bytes() ?: throw IOException("Empty tracker reply")
            val root = Bencode.decode(body) as? Map<*, *> ?: throw IOException("Bad tracker reply")
            (root["failure reason"] as? ByteArray)?.let {
                throw IOException(it.toString(Charsets.UTF_8))
            }
            val peers = ArrayList<PeerAddress>()
            when (val rawPeers = root["peers"]) {
                is ByteArray -> parseCompactV4(rawPeers, peers)
                is List<*> -> {
                    for (entry in rawPeers) {
                        val map = entry as? Map<*, *> ?: continue
                        val ip = (map["ip"] as? ByteArray)?.toString(Charsets.UTF_8)
                            ?: (map["ip"] as? String)
                        val portValue = (map["port"] as? Long)?.toInt() ?: continue
                        if (!ip.isNullOrBlank() && portValue in 1..65535) {
                            runCatching { peers.add(PeerAddress(InetAddress.getByName(ip), portValue)) }
                        }
                    }
                }
            }
            (root["peers6"] as? ByteArray)?.let { parseCompactV6(it, peers) }
            val interval = (root["interval"] as? Long)?.toInt()?.coerceIn(60, 3600) ?: 1800
            return AnnounceResult(peers.distinctBy { it.key }, interval)
        }
    }

    private fun announceUdp(
        tracker: String,
        infoHash: ByteArray,
        peerId: ByteArray,
        left: Long,
        downloaded: Long,
        uploaded: Long,
        event: String?,
        port: Int,
    ): AnnounceResult {
        val uri = URI(tracker)
        val host = uri.host ?: throw IOException("Bad UDP tracker address")
        val trackerPort = if (uri.port > 0) uri.port else 80
        val address = InetAddress.getByName(host)
        val random = Random()
        val socket = DatagramSocket()
        socket.soTimeout = 5000
        try {
            socket.connect(address, trackerPort)

            // Step 1: connect request -> connection id valid for one minute.
            val connectTx = random.nextInt()
            val connectBuf = ByteBuffer.allocate(16).order(ByteOrder.BIG_ENDIAN)
            connectBuf.putLong(PROTOCOL_ID)
            connectBuf.putInt(ACTION_CONNECT)
            connectBuf.putInt(connectTx)
            sendPacket(socket, connectBuf.array(), address, trackerPort)

            val connectReply = receiveMatching(socket, connectTx) { buf ->
                buf.int == ACTION_CONNECT
            }
            val connectionId = connectReply.long

            // Step 2: announce request.
            val announceTx = random.nextInt()
            val eventCode = when (event) {
                "completed" -> 1
                "started" -> 2
                "stopped" -> 3
                else -> 0
            }
            val announceBuf = ByteBuffer.allocate(98).order(ByteOrder.BIG_ENDIAN)
            announceBuf.putLong(connectionId)
            announceBuf.putInt(ACTION_ANNOUNCE)
            announceBuf.putInt(announceTx)
            announceBuf.put(infoHash)
            announceBuf.put(peerId)
            announceBuf.putLong(downloaded.coerceAtLeast(0))
            announceBuf.putLong(left.coerceAtLeast(0))
            announceBuf.putLong(uploaded.coerceAtLeast(0))
            announceBuf.putInt(eventCode)
            announceBuf.putInt(0)
            announceBuf.putInt(random.nextInt())
            announceBuf.putInt(50)
            announceBuf.putShort(port.toShort())
            sendPacket(socket, announceBuf.array(), address, trackerPort)

            val replyPacket = receivePacket(socket)
            val buf = ByteBuffer.wrap(replyPacket.data, 0, replyPacket.length).order(ByteOrder.BIG_ENDIAN)
            if (replyPacket.length < 20) throw IOException("Short UDP tracker reply")
            val action = buf.getInt(0)
            val tx = buf.getInt(4)
            if (action == ACTION_ERROR && replyPacket.length > 8) {
                val message = String(replyPacket.data, 8, replyPacket.length - 8, Charsets.UTF_8)
                throw IOException(message)
            }
            if (action != ACTION_ANNOUNCE || tx != announceTx) throw IOException("Unexpected UDP reply")
            val interval = buf.getInt(8).coerceIn(60, 3600)
            val peers = ArrayList<PeerAddress>()
            var offset = 20
            while (offset + 6 <= replyPacket.length) {
                val ip = replyPacket.data.copyOfRange(offset, offset + 4)
                val peerPort = ((replyPacket.data[offset + 4].toInt() and 0xFF) shl 8) or
                    (replyPacket.data[offset + 5].toInt() and 0xFF)
                runCatching { peers.add(PeerAddress(InetAddress.getByAddress(ip), peerPort)) }
                offset += 6
            }
            return AnnounceResult(peers.distinctBy { it.key }, interval)
        } finally {
            runCatching { socket.close() }
        }
    }

    private class Reply(val long: Long)

    private fun receiveMatching(
        socket: DatagramSocket,
        expectedTx: Int,
        accept: (ByteBuffer) -> Boolean,
    ): Reply {
        var attempts = 0
        while (attempts < 3) {
            attempts++
            val packet = receivePacket(socket)
            if (packet.length < 16) continue
            val buf = ByteBuffer.wrap(packet.data, 0, packet.length).order(ByteOrder.BIG_ENDIAN)
            val action = buf.getInt(0)
            val tx = buf.getInt(4)
            if (action == ACTION_ERROR) {
                val message = String(packet.data, 8, packet.length - 8, Charsets.UTF_8)
                throw IOException(message)
            }
            if (tx == expectedTx && accept(buf)) {
                return Reply(buf.getLong(8))
            }
        }
        throw IOException("UDP tracker did not answer")
    }

    private fun sendPacket(socket: DatagramSocket, data: ByteArray, address: InetAddress, port: Int) {
        socket.send(DatagramPacket(data, data.size, address, port))
    }

    private fun receivePacket(socket: DatagramSocket): DatagramPacket {
        val buffer = ByteArray(4096)
        val packet = DatagramPacket(buffer, buffer.size)
        socket.receive(packet)
        return packet
    }

    private fun parseCompactV4(data: ByteArray, out: MutableList<PeerAddress>) {
        var offset = 0
        while (offset + 6 <= data.size) {
            val ip = data.copyOfRange(offset, offset + 4)
            val port = ((data[offset + 4].toInt() and 0xFF) shl 8) or (data[offset + 5].toInt() and 0xFF)
            runCatching { out.add(PeerAddress(InetAddress.getByAddress(ip), port)) }
            offset += 6
        }
    }

    private fun parseCompactV6(data: ByteArray, out: MutableList<PeerAddress>) {
        var offset = 0
        while (offset + 18 <= data.size) {
            val ip = data.copyOfRange(offset, offset + 16)
            val port = ((data[offset + 16].toInt() and 0xFF) shl 8) or (data[offset + 17].toInt() and 0xFF)
            runCatching { out.add(PeerAddress(InetAddress.getByAddress(ip), port)) }
            offset += 18
        }
    }

    private fun percentEncode(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 3)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            val unreserved = (v in 'A'.code..'Z'.code) || (v in 'a'.code..'z'.code) ||
                (v in '0'.code..'9'.code) || v == '-'.code || v == '_'.code || v == '.'.code || v == '~'.code
            if (unreserved) {
                sb.append(v.toChar())
            } else {
                sb.append('%')
                sb.append("0123456789ABCDEF"[v ushr 4])
                sb.append("0123456789ABCDEF"[v and 0x0F])
            }
        }
        return sb.toString()
    }

    private const val PROTOCOL_ID = 0x41727101980L
    private const val ACTION_CONNECT = 0
    private const val ACTION_ANNOUNCE = 1
    private const val ACTION_ERROR = 3
}
