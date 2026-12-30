package ir.rakhsh.dl.util

import org.json.JSONObject

/**
 * Tiny map of "host -> remembered connection count" stored as JSON in settings.
 *
 * The app writes to it on its own (for example, a host that refuses byte ranges is remembered
 * with one connection), so it is kept intentionally small and forgiving: unreadable input is
 * treated as empty instead of failing a download.
 */
object SiteConnections {

    private const val MAX_ENTRIES = 40

    fun get(json: String, host: String?): Int? {
        val key = normalize(host) ?: return null
        if (json.isBlank()) return null
        return runCatching {
            val obj = JSONObject(json)
            if (!obj.has(key)) return null
            obj.optInt(key, 0).takeIf { it in 1..32 }
        }.getOrNull()
    }

    fun put(json: String, host: String?, connections: Int): String {
        val key = normalize(host) ?: return json
        val value = connections.coerceIn(1, 32)
        val obj = runCatching { if (json.isBlank()) JSONObject() else JSONObject(json) }
            .getOrElse { JSONObject() }
        obj.put(key, value)
        // Keep the file bounded; drop the oldest keys (JSONObject keeps insertion order).
        while (obj.length() > MAX_ENTRIES) {
            val first = obj.keys().next()
            obj.remove(first)
        }
        return obj.toString()
    }

    /** Human-friendly form for settings: one "host connections" pair per line. */
    fun toLines(json: String): String {
        if (json.isBlank()) return ""
        return runCatching {
            val obj = JSONObject(json)
            obj.keys().asSequence()
                .mapNotNull { key ->
                    val value = obj.optInt(key, 0)
                    if (value in 1..32) "$key $value" else null
                }
                .sorted()
                .joinToString("\n")
        }.getOrDefault("")
    }

    /** Parses "host connections" lines back into the stored JSON, ignoring bad lines. */
    fun fromLines(text: String): String {
        val obj = JSONObject()
        text.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEach
            val parts = line.split(Regex("\\s+"))
            if (parts.size < 2) return@forEach
            val count = parts.last().toIntOrNull()?.takeIf { it in 1..32 } ?: return@forEach
            val key = normalize(parts.dropLast(1).joinToString("")) ?: return@forEach
            obj.put(key, count)
        }
        while (obj.length() > MAX_ENTRIES) {
            obj.remove(obj.keys().next())
        }
        return if (obj.length() == 0) "" else obj.toString()
    }

    private fun normalize(host: String?): String? =
        host?.trim()?.lowercase()?.trimEnd('.')?.takeIf { it.isNotEmpty() }
}
