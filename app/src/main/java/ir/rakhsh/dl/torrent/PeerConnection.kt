package ir.rakhsh.dl.torrent

import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket

/**
 * One BitTorrent peer connection: handshake, length-prefixed messages and the extension
 * handshake used to fetch magnet metadata (BEP 10 / BEP 9).
 */
class PeerConnection(
    val address: PeerAddress,
    private val infoHash: ByteArray,
    private val peerId: ByteArray,
) : Closeable {

    private val socket = Socket()
    private var input: DataInputStream? = null
    private var output: DataOutputStream? = null

    var supportsExtended: Boolean = false
        private set

    fun connect(timeoutMs: Int = 8000) {
        socket.tcpNoDelay = true
        socket.connect(InetSocketAddress(address.address, address.port), timeoutMs)
        socket.soTimeout = READ_TIMEOUT_MS
        val ins = DataInputStream(socket.getInputStream().buffered())
        val outs = DataOutputStream(socket.getOutputStream().buffered())
        input = ins
        output = outs

        val handshake = ByteArray(68)
        handshake[0] = 19
        "BitTorrent protocol".toByteArray(Charsets.US_ASCII).copyInto(handshake, 1)
        handshake[25] = (handshake[25].toInt() or 0x10).toByte()
        infoHash.copyInto(handshake, 28)
        peerId.copyInto(handshake, 48, 0, 20)
        outs.write(handshake)
        outs.flush()

        val reply = ByteArray(68)
        ins.readFully(reply)
        if (reply[0].toInt() != 19) throw IOException("Not a BitTorrent peer")
        if (String(reply, 1, 19, Charsets.US_ASCII) != "BitTorrent protocol") {
            throw IOException("Not a BitTorrent peer")
        }
        for (i in 0 until 20) {
            if (reply[28 + i] != infoHash[i]) throw IOException("Torrent info hash mismatch")
        }
        supportsExtended = (reply[25].toInt() and 0x10) != 0
    }

    fun send(id: Int, payload: ByteArray = EMPTY) {
        val outs = output ?: throw IOException("Not connected")
        outs.writeInt(1 + payload.size)
        outs.writeByte(id)
        if (payload.isNotEmpty()) outs.write(payload)
        outs.flush()
    }

    fun sendExtended(extId: Int, payload: ByteArray) {
        val body = ByteArray(payload.size + 1)
        body[0] = extId.toByte()
        payload.copyInto(body, 1)
        send(ID_EXTENDED, body)
    }

    /** Shortens the read wait while a peer is being probed for metadata or pieces. */
    fun setReadTimeout(millis: Int) {
        runCatching { socket.soTimeout = millis }
    }

    fun sendKeepAlive() {
        val outs = output ?: return
        outs.writeInt(0)
        outs.flush()
    }

    fun sendBitfield(done: BooleanArray) {
        val bytes = ByteArray((done.size + 7) / 8)
        for (i in done.indices) {
            if (done[i]) {
                bytes[i / 8] = (bytes[i / 8].toInt() or (0x80 ushr (i % 8))).toByte()
            }
        }
        send(ID_BITFIELD, bytes)
    }

    /** Reads one message; keep-alives arrive as id -1. Throws on EOF or socket timeout. */
    fun read(): WireMessage {
        val ins = input ?: throw IOException("Not connected")
        val length = ins.readInt()
        if (length == 0) return WireMessage(-1, EMPTY)
        if (length < 0 || length > MAX_MESSAGE) throw IOException("Bad message length $length")
        val id = ins.readUnsignedByte()
        val payload = ByteArray(length - 1)
        if (payload.isNotEmpty()) ins.readFully(payload)
        return WireMessage(id, payload)
    }

    override fun close() {
        runCatching { socket.close() }
    }

    data class WireMessage(val id: Int, val payload: ByteArray)

    companion object {
        val EMPTY = ByteArray(0)
        const val READ_TIMEOUT_MS = 20_000
        private const val MAX_MESSAGE = 1 shl 20

        const val ID_KEEP_ALIVE = -1
        const val ID_CHOKE = 0
        const val ID_UNCHOKE = 1
        const val ID_INTERESTED = 2
        const val ID_NOT_INTERESTED = 3
        const val ID_HAVE = 4
        const val ID_BITFIELD = 5
        const val ID_REQUEST = 6
        const val ID_PIECE = 7
        const val ID_CANCEL = 8
        const val ID_PORT = 9
        const val ID_EXTENDED = 20
    }
}
