package ir.rakhsh.dl.util

import android.content.Context
import java.io.File

/**
 * Streaming downloads (HLS/DASH) write every segment to a work folder in `cacheDir` and
 * merge them there before copying the result to the user's folder. A finished or failed
 * download removes its own folder, but a killed process leaves the folder behind for good.
 * On phones that stream often, those leftovers are what make the app's cache grow without
 * any upper bound. This only touches the app's own `hls-*` and `dash-*` folders.
 */
object CacheCleaner {

    /** Above this size the app trims caches it owns at start-up. */
    const val MAX_CACHE_BYTES = 128L * 1024 * 1024

    private val STREAM_PREFIXES = listOf("hls-", "dash-")

    /** Removes leftover stream work folders. Call at start-up, before any stream runs. */
    fun purgeStreamWorkDirs(context: Context) {
        val cacheDir = runCatching { context.cacheDir }.getOrNull() ?: return
        runCatching {
            cacheDir.listFiles()?.forEach { child ->
                val isStreamDir = child.isDirectory && STREAM_PREFIXES.any { child.name.startsWith(it) }
                if (isStreamDir) child.deleteRecursively()
            }
        }
    }

    /**
     * Size of the folders the app is allowed to trim: `cacheDir` plus WebView's data folder
     * (`app_webview`), where its HTTP cache lives and which has no size limit of its own.
     */
    fun cacheSize(context: Context): Long {
        val dirs = listOfNotNull(
            runCatching { context.cacheDir }.getOrNull(),
            runCatching { File(context.dataDir, "app_webview") }.getOrNull(),
        )
        return dirs.sumOf { dir ->
            runCatching {
                if (dir.isDirectory) dir.walkBottomUp().filter { it.isFile }.sumOf { it.length() } else 0L
            }.getOrDefault(0L)
        }
    }
}
