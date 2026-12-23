package ir.rakhsh.dl.update

import ir.rakhsh.dl.BuildConfig
import ir.rakhsh.dl.engine.ClientHolder
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/** Result of comparing this build with the latest version listed on Cafe Bazaar. */
sealed interface UpdateResult {
    data class UpToDate(val current: String, val latest: String) : UpdateResult
    data class Available(val current: String, val latest: String) : UpdateResult
    data class Failed(val current: String) : UpdateResult
}

/**
 * Reads the published version from the app's Cafe Bazaar page.
 *
 * The page carries standard JSON-LD metadata (`SoftwareApplication.softwareVersion`). That
 * field is preferred; the visible "نسخه: …" footer is a fallback when metadata is absent.
 */
class UpdateChecker(private val clients: ClientHolder) {

    suspend fun check(): UpdateResult = withContext(Dispatchers.IO) {
        val current = BuildConfig.VERSION_NAME
        try {
            val latest = fetchLatestVersion()
            if (Version.compare(latest, current) > 0) {
                UpdateResult.Available(current, latest)
            } else {
                UpdateResult.UpToDate(current, latest)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            UpdateResult.Failed(current)
        } catch (_: RuntimeException) {
            UpdateResult.Failed(current)
        }
    }

    private fun fetchLatestVersion(): String {
        val request = Request.Builder()
            .url(UPDATE_PAGE_URL)
            .header("User-Agent", BROWSER_UA)
            .header("Accept", "text/html,application/xhtml+xml")
            .header("Accept-Language", "fa,en;q=0.8")
            .build()
        clients.get().newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val body = response.body?.string() ?: throw IOException("Empty page")
            return parseVersion(body) ?: throw IOException("Version not found")
        }
    }

    companion object {
        /** The store listing the user asked the app to check and open. */
        const val UPDATE_PAGE_URL = "http://cafebazaar.ir/app/?id=ir.rakhsh.dl&ref=share"

        // Some CDN edges reject unknown or empty clients; a normal browser UA is served.
        private const val BROWSER_UA =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        private val SOFTWARE_VERSION = Regex("\"softwareVersion\"\\s*:\\s*\"([^\"]+)\"")
        private val VISIBLE_VERSION = Regex("""نسخه:?\s*([0-9۰-۹٠-٩]+(?:\.[0-9۰-۹٠-٩]+)+)""")

        internal fun parseVersion(html: String): String? {
            SOFTWARE_VERSION.find(html)?.groupValues?.getOrNull(1)
                ?.let(::toAsciiDigits)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { return it }
            VISIBLE_VERSION.find(html)?.groupValues?.getOrNull(1)
                ?.let(::toAsciiDigits)
                ?.takeIf { it.isNotEmpty() }
                ?.let { return it }
            return null
        }

        private fun toAsciiDigits(value: String): String = buildString(value.length) {
            for (ch in value) {
                when (ch) {
                    in '۰'..'۹' -> append('0' + (ch - '۰'))
                    in '٠'..'٩' -> append('0' + (ch - '٠'))
                    else -> append(ch)
                }
            }
        }
    }
}

/** Numeric version comparison: 1.7.10 is newer than 1.7.9. */
object Version {
    fun compare(a: String, b: String): Int {
        val left = parts(a)
        val right = parts(b)
        val size = maxOf(left.size, right.size)
        for (i in 0 until size) {
            val diff = left.getOrElse(i) { 0 }.compareTo(right.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return 0
    }

    private fun parts(value: String): List<Int> =
        value.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
            .split('.')
            .map { part -> part.trim().takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }

    /** True when [candidate] looks like a dotted version number (used to reject junk values). */
    fun looksValid(candidate: String): Boolean =
        Regex("""\d+(\.\d+)+""").matches(candidate.trim())
}
