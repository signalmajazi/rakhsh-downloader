package ir.rakhsh.dl.storage

import android.content.Context
import ir.rakhsh.dl.data.db.DownloadEntity
import ir.rakhsh.dl.data.model.Category
import java.io.BufferedInputStream
import java.io.IOException
import java.util.zip.ZipInputStream

/** What an unpack attempt produced, enough to pick the right sentence for the user. */
data class ZipExtraction(val extracted: Int, val skipped: Int, val ok: Boolean) {
    val nothingDone: Boolean get() = extracted == 0
}

/**
 * Unpacks a finished ZIP into a folder next to it, using the same public storage path as a
 * normal download so file managers see the result.
 *
 * Entries are flattened to their bare file names and written one at a time. Flattening is
 * what makes path traversal ("../../etc/x") impossible: no name from the archive can ever
 * reach outside the target folder. The expansion is capped so a small "zip bomb" cannot
 * fill the phone.
 */
object ZipExtractor {

    private const val MAX_ENTRIES = 1500
    private const val MAX_TOTAL_BYTES = 1_500_000_000L
    private const val MAX_ONE_ENTRY = 512L * 1024 * 1024

    fun isZip(name: String): Boolean =
        name.substringAfterLast('.', "").equals("zip", ignoreCase = true)

    /** The folder the archive unpacks into, e.g. "photos (extracted)". */
    fun targetFolder(entity: DownloadEntity): String {
        val base = entity.fileName.substringBeforeLast('.').ifBlank { "archive" }
        return "$base (extracted)"
    }

    fun extract(context: Context, storage: StorageManager, entity: DownloadEntity): ZipExtraction {
        if (!isZip(entity.fileName)) return ZipExtraction(0, 0, false)
        val uri = FileActions.fileUri(context, entity) ?: return ZipExtraction(0, 0, false)
        val stream = runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
            ?: return ZipExtraction(0, 0, false)

        val folder = targetFolder(entity)
        val buffer = ByteArray(32 * 1024)
        var extracted = 0
        var skipped = 0
        var total = 0L

        return try {
            ZipInputStream(BufferedInputStream(stream)).use { zip ->
                while (extracted + skipped < MAX_ENTRIES * 2) {
                    val entry = runCatching { zip.nextEntry }.getOrNull() ?: break
                    if (entry.isDirectory) {
                        runCatching { zip.closeEntry() }
                        continue
                    }
                    val name = entry.name.substringAfterLast('/').substringAfterLast('\\')
                    if (name.isBlank() || name.startsWith(".") || extracted + skipped >= MAX_ENTRIES) {
                        skipped++
                        runCatching { zip.closeEntry() }
                        continue
                    }

                    val handle = runCatching {
                        storage.openNew(
                            fileName = name,
                            mime = storage.suggestedMime(name),
                            category = Category.ARCHIVE,
                            subFolder = folder,
                        )
                    }.getOrNull()
                    if (handle == null) {
                        skipped++
                        runCatching { zip.closeEntry() }
                        continue
                    }

                    var written = 0L
                    var abort = false
                    while (true) {
                        val read = runCatching { zip.read(buffer) }.getOrElse { -1 }
                        if (read <= 0) break
                        if (written + read > MAX_ONE_ENTRY || total + read > MAX_TOTAL_BYTES) {
                            abort = true
                            break
                        }
                        try {
                            handle.target.writeAt(written, buffer, 0, read)
                        } catch (_: IOException) {
                            abort = true
                            break
                        }
                        written += read
                        total += read
                    }

                    if (abort) {
                        runCatching { handle.target.discard() }
                        skipped++
                    } else {
                        runCatching { handle.target.finish() }
                            .onSuccess { extracted++ }
                            .onFailure { skipped++ }
                    }
                }
            }
            ZipExtraction(extracted, skipped, ok = extracted > 0)
        } catch (_: Exception) {
            ZipExtraction(extracted, skipped, ok = extracted > 0)
        }
    }
}