package ir.rakhsh.dl.util

/**
 * Decides whether a host should skip the manual proxy. Entries are one per line:
 * an exact host ("example.com"), a subdomain suffix ("*.example.com") or a bare
 * suffix starting with a dot (".example.com"). Matching ignores case and a
 * trailing dot, and a plain entry also covers its subdomains — that is what a
 * user typing "corp.local" expects.
 */
object ProxyBypass {

    fun matches(host: String?, list: String): Boolean {
        val target = normalize(host) ?: return false
        if (list.isBlank()) return false
        return list.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .any { entry -> matchesEntry(target, entry) }
    }

    private fun matchesEntry(host: String, rawEntry: String): Boolean {
        val entry = normalizeEntry(rawEntry) ?: return false
        if (entry == "*") return true
        return host == entry || host.endsWith(".$entry")
    }

    private fun normalize(host: String?): String? {
        val clean = host?.trim()?.lowercase()?.trimEnd('.')?.takeIf { it.isNotEmpty() } ?: return null
        return clean
    }

    private fun normalizeEntry(raw: String): String? {
        var entry = raw.trim().lowercase().trimEnd('.')
        // A user may paste a full URL; keep just the host part.
        entry = entry.substringAfter("://", entry)
        entry = entry.substringBefore('/')
        entry = entry.substringBefore(':')
        entry = entry.removePrefix("*.").removePrefix(".")
        return entry.takeIf { it.isNotEmpty() }
    }
}
