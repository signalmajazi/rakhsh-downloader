package ir.rakhsh.dl.engine

import java.io.IOException

/**
 * Failures are stored as stable codes instead of English text, so the UI can show a
 * localized sentence and the database stays language-independent.
 */
object ErrorCodes {

    const val NETWORK = "NETWORK"
    const val INCOMPLETE = "INCOMPLETE"
    const val NO_SIZE = "NO_SIZE"
    const val RANGE = "RANGE"
    const val STORAGE = "STORAGE"
    const val UNKNOWN = "UNKNOWN"
    const val HTTP_PREFIX = "HTTP_"

    fun from(error: Throwable): String {
        val message = error.message.orEmpty()
        return when {
            message.startsWith("HTTP ") ->
                HTTP_PREFIX + message.removePrefix("HTTP ").trim().takeWhile { it.isDigit() }

            message.contains("file size", ignoreCase = true) -> NO_SIZE
            message.contains("range", ignoreCase = true) -> RANGE
            isStorageMessage(message) -> STORAGE
            message.contains("complete", ignoreCase = true) ||
                message.contains("shorter", ignoreCase = true) -> INCOMPLETE
            error is IOException -> NETWORK
            else -> UNKNOWN
        }
    }

    /**
     * True when trying the same link again can plausibly work, so the queue may wait for the
     * network or retry on its own instead of showing a failure the user has to poke.
     *
     * A dropped socket, a timeout, a DNS hiccup and a busy or overloaded server (408/429/5xx)
     * are temporary. A wrong size, a refused range, a missing file (404), an auth problem
     * (401/403) or a full disk will not fix themselves, so those stay final failures.
     */
    fun isTransient(error: Throwable): Boolean {
        if (error !is IOException) return false
        val message = error.message.orEmpty().trim()
        if (message.startsWith("HTTP ")) {
            val status = message.removePrefix("HTTP ").trim().takeWhile { it.isDigit() }.toIntOrNull()
                ?: return false
            return status == 408 || status == 425 || status == 429 || status in 500..599
        }
        if (message.isEmpty()) return error !is java.io.FileNotFoundException
        val lower = message.lowercase()
        if (isStorageMessage(lower)) return false
        val final = listOf(
            "file size",
            "range",
            "shorter than expected",
            "did not finish complete",
            "did not report a file size",
            "unreadable content-range",
            "instead of",
            "empty response",
            "not the expected",
        )
        if (final.any { lower.contains(it) }) return false
        return true
    }

    private fun isStorageMessage(message: String): Boolean {
        val lower = message.lowercase()
        return lower.contains("space") ||
            lower.contains("storage") ||
            lower.contains("destination") ||
            lower.contains("could not write") ||
            lower.contains("could not create") ||
            lower.contains("could not open") ||
            lower.contains("read-only") ||
            lower.contains("enospc") ||
            lower.contains("disk full")
    }

    /** @return the HTTP status carried by a stored code, or null for other codes. */
    fun httpStatus(code: String?): String? =
        code?.takeIf { it.startsWith(HTTP_PREFIX) }?.removePrefix(HTTP_PREFIX)?.takeIf { it.isNotEmpty() }
}
