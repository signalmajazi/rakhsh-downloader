package ir.rakhsh.dl.torrent

import java.io.ByteArrayOutputStream
import java.security.MessageDigest

/**
 * Bencode encoder/decoder used by the torrent engine. Values are represented as:
 * ByteArray (byte strings), Long (integers), List<Any?> (lists) and
 * LinkedHashMap<String, Any?> (dictionaries keyed by ISO-8859-1 strings).
 */
object Bencode {

    fun decode(data: ByteArray): Any? = BencodeReader(data).readValue()

    fun encode(value: Any?): ByteArray {
        val out = ByteArrayOutputStream()
        write(out, value)
        return out.toByteArray()
    }

    private fun write(out: ByteArrayOutputStream, value: Any?) {
        when (value) {
            is ByteArray -> {
                out.write(value.size.toString().toByteArray(Charsets.US_ASCII))
                out.write(':'.code)
                out.write(value)
            }
            is String -> write(out, value.toByteArray(Charsets.UTF_8))
            is Int -> write(out, value.toLong())
            is Long -> {
                out.write('i'.code)
                out.write(value.toString().toByteArray(Charsets.US_ASCII))
                out.write('e'.code)
            }
            is Boolean -> write(out, if (value) 1L else 0L)
            is List<*> -> {
                out.write('l'.code)
                value.forEach { write(out, it) }
                out.write('e'.code)
            }
            is Map<*, *> -> {
                out.write('d'.code)
                value.entries
                    .map { it.key.toString() to it.value }
                    .sortedBy { it.first }
                    .forEach { (key, item) ->
                        write(out, key)
                        write(out, item)
                    }
                out.write('e'.code)
            }
            null -> write(out, 0L)
            else -> write(out, value.toString())
        }
    }

    fun sha1(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-1").digest(bytes)

    fun hex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append("0123456789abcdef"[v ushr 4])
            sb.append("0123456789abcdef"[v and 0x0F])
        }
        return sb.toString()
    }

    fun fromHex(hex: String): ByteArray? {
        if (hex.length % 2 != 0) return null
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            val hi = Character.digit(hex[i * 2], 16)
            val lo = Character.digit(hex[i * 2 + 1], 16)
            if (hi < 0 || lo < 0) return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    /** Base32 (RFC 4648, no padding) decoder used for 32-character magnet hashes. */
    fun fromBase32(text: String): ByteArray? {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        val up = text.uppercase()
        var buffer = 0
        var bits = 0
        val out = ByteArrayOutputStream()
        for (c in up) {
            val v = alphabet.indexOf(c)
            if (v < 0) return null
            buffer = (buffer shl 5) or v
            bits += 5
            if (bits >= 8) {
                bits -= 8
                out.write((buffer shr bits) and 0xFF)
            }
        }
        return out.toByteArray()
    }
}

/** Cursor-based decoder so callers can read the payload that follows a bencoded dictionary. */
class BencodeReader(private val data: ByteArray, var pos: Int = 0) {

    fun peek(): Int = if (pos < data.size) data[pos].toInt() and 0xFF else -1

    fun expectEnd(): Boolean = peek() == 'e'.code

    fun readValue(): Any? = readValue(0)

    private fun readValue(depth: Int): Any? {
        if (depth > MAX_DEPTH) throw IllegalArgumentException("Bencode nesting too deep")
        return when (peek()) {
            'i'.code -> readLong()
            'l'.code -> {
                pos++
                val list = ArrayList<Any?>()
                while (!expectEnd()) {
                    if (peek() == -1) throw IllegalArgumentException("Truncated list")
                    list.add(readValue(depth + 1))
                    if (list.size > MAX_ITEMS) throw IllegalArgumentException("Bencode list too large")
                }
                pos++
                list
            }
            'd'.code -> {
                pos++
                val map = LinkedHashMap<String, Any?>()
                while (!expectEnd()) {
                    if (peek() == -1) throw IllegalArgumentException("Truncated dictionary")
                    val key = String(readBytes(), Charsets.ISO_8859_1)
                    map[key] = readValue(depth + 1)
                    if (map.size > MAX_ITEMS) throw IllegalArgumentException("Bencode dictionary too large")
                }
                pos++
                map
            }
            -1 -> throw IllegalArgumentException("Unexpected end of data")
            else -> readBytes()
        }
    }

    fun readLong(): Long {
        if (peek() != 'i'.code) throw IllegalArgumentException("Expected integer")
        pos++
        val end = indexOf('e'.code, pos)
        val length = end - pos
        if (length <= 0 || length > 20) throw IllegalArgumentException("Bad integer")
        val value = String(data, pos, length, Charsets.US_ASCII).toLongOrNull()
            ?: throw IllegalArgumentException("Bad integer")
        pos = end + 1
        return value
    }

    fun readBytes(): ByteArray {
        val end = indexOf(':'.code, pos)
        val lengthText = String(data, pos, end - pos, Charsets.US_ASCII)
        if (lengthText.isEmpty() || lengthText.length > 10 || lengthText.any { !it.isDigit() }) {
            throw IllegalArgumentException("Bad string length")
        }
        val length = lengthText.toLongOrNull()
            ?.takeIf { it in 0..MAX_STRING }
            ?: throw IllegalArgumentException("Bad string length")
        val start = end + 1
        if (start.toLong() + length > data.size) throw IllegalArgumentException("Truncated string")
        val out = data.copyOfRange(start, start + length.toInt())
        pos = start + length.toInt()
        return out
    }

    private companion object {
        const val MAX_DEPTH = 32
        const val MAX_ITEMS = 200_000
        const val MAX_STRING = 32L * 1024L * 1024L
    }

    private fun indexOf(byte: Int, from: Int): Int {
        var i = from
        while (i < data.size) {
            if ((data[i].toInt() and 0xFF) == byte) return i
            i++
        }
        throw IllegalArgumentException("Truncated bencode")
    }
}
