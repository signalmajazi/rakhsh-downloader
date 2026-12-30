package ir.rakhsh.dl.util

import org.json.JSONObject

/** Per-host User-Agent / Referer pair. Either field may be null. */
data class SiteHeader(val userAgent: String?, val referer: String?)

/**
 * Host-specific request headers stored as JSON in settings. A site that checks the browser
 * or the page it was embedded in keeps working without changing the global User-Agent.
 */
object SiteHeaders {

    private const val MAX_ENTRIES = 60
    private const val MAX_VALUE = 600

    fun get(json: String, host: String?): SiteHeader? {
        val key = normalize(host) ?: return null
        if (json.isBlank()) return null
        return runCatching {
            val root = JSONObject(json)
            val item = root.optJSONObject(key) ?: return null
            val ua = item.optString("ua").trim().take(MAX_VALUE).takeIf { it.isNotEmpty() }
            val ref = item.optString("ref").trim().take(MAX_VALUE).takeIf { it.isNotEmpty() }
            if (ua == null && ref == null) null else SiteHeader(ua, ref)
        }.getOrNull()
    }

    /** Human-friendly form: one "host | user agent | referer" line per rule. */
    fun toLines(json: String): String {
        if (json.isBlank()) return ""
        return runCatching {
            val root = JSONObject(json)
            root.keys().asSequence()
                .mapNotNull { key ->
                    val item = root.optJSONObject(key) ?: return@mapNotNull null
                    val ua = item.optString("ua").trim()
                    val ref = item.optString("ref").trim()
                    if (ua.isEmpty() && ref.isEmpty()) null else "$key | $ua | $ref"
                }
                .sorted()
                .joinToString("\n")
        }.getOrDefault("")
    }

    /** Parses lines back into JSON. A line with only a host and a UA is fine; bad lines skip. */
    fun fromLines(text: String): String {
        val root = JSONObject()
        text.lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEach
            val parts = line.split('|').map { it.trim() }
            if (parts.size < 2) return@forEach
            val key = normalize(parts[0]) ?: return@forEach
            val ua = parts.getOrNull(1).orEmpty().take(MAX_VALUE)
            val ref = parts.getOrNull(2).orEmpty().take(MAX_VALUE)
            if (ua.isEmpty() && ref.isEmpty()) return@forEach
            val item = JSONObject()
            if (ua.isNotEmpty()) item.put("ua", ua)
            if (ref.isNotEmpty()) item.put("ref", ref)
            root.put(key, item)
        }
        while (root.length() > MAX_ENTRIES) {
            root.remove(root.keys().next())
        }
        return if (root.length() == 0) "" else root.toString()
    }

    /** Replaces one host's rule while editing from a screen; blank fields remove it. */
    fun put(json: String, host: String?, userAgent: String?, referer: String?): String {
        val key = normalize(host) ?: return json
        val root = runCatching { if (json.isBlank()) JSONObject() else JSONObject(json) }
            .getOrElse { JSONObject() }
        val ua = userAgent?.trim()?.take(MAX_VALUE).orEmpty()
        val ref = referer?.trim()?.take(MAX_VALUE).orEmpty()
        if (ua.isEmpty() && ref.isEmpty()) {
            root.remove(key)
        } else {
            val item = JSONObject()
            if (ua.isNotEmpty()) item.put("ua", ua)
            if (ref.isNotEmpty()) item.put("ref", ref)
            root.put(key, item)
        }
        while (root.length() > MAX_ENTRIES) {
            root.remove(root.keys().next())
        }
        return if (root.length() == 0) "" else root.toString()
    }

    /** Rule for a full URL, using its host. */
    fun forUrl(json: String, url: String): SiteHeader? {
        val host = runCatching { java.net.URI(url).host }.getOrNull() ?: return null
        return get(json, host)
    }

    private fun normalize(host: String?): String? =
        host?.trim()?.lowercase()?.trimEnd('.')?.takeIf { it.isNotEmpty() && '|' !in it && it.length <= 120 }
}