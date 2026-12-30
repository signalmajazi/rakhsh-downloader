package ir.rakhsh.dl.storage

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import ir.rakhsh.dl.data.model.Category
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * A seekable destination for a running download.
 *
 * Every implementation supports positioned writes, so several connections can write
 * to different offsets of the same file without locking each other out.
 */
interface DownloadTarget {
    val location: String

    fun writeAt(position: Long, data: ByteArray, offset: Int, length: Int)

    /** Reserve the space up front so offset writes never leave a hole and disk-full fails early. */
    fun preallocate(total: Long)

    /**
     * Throw away old bytes from a failed or restarted attempt before a fresh plan writes
     * from zero, then reserve the full size again.
     */
    fun reset(total: Long) {
        preallocate(total)
    }

    fun size(): Long

    /** Flush, close and publish the finished file. */
    fun finish()

    /** Close but keep the partial data so it can be resumed later. */
    fun close()

    /** Close and delete everything. */
    fun discard()
}

class TargetHandle(
    val target: DownloadTarget,
    val fileName: String,
    val location: String,
    val isPublic: Boolean,
    /** Set only when the file lives in a tree the user picked through SAF. */
    val treeUri: String? = null,
    val treePath: String? = null,
)

class StorageManager(
    private val context: Context,
    /** Current sub-folder under Downloads, kept in sync with settings by the container. */
    private val folderProvider: () -> String = { "Rakhsh" },
    private val categoryFoldersProvider: () -> Boolean = { false },
    /** The current "this site goes into that folder" rules, as JSON. */
    private val siteRulesProvider: () -> String = { "" },
) {

    /**
     * Full relative path for a file, e.g. "Download/Rakhsh/Video".
     *
     * A per-site rule wins over the category sub-folder: if the user said "YouTube goes into
     * YouTube", that is more specific than "videos go into Video".
     */
    private fun relativeFolder(category: Category, host: String? = null): String {
        val base = folderProvider().ifBlank { "Rakhsh" }
        val site = SiteFolders.folderFor(SiteFolders.parse(siteRulesProvider()), host)
        if (site != null) return "$base/$site"
        return if (categoryFoldersProvider()) "$base/${category.folder}" else base
    }

    fun suggestedMime(fileName: String): String = when (fileName.substringAfterLast('.', "").lowercase()) {
        "mp4", "mkv", "avi", "mov", "webm", "flv", "ts" -> "video/*"
        "mp3", "m4a", "ogg", "opus", "wav", "flac", "aac" -> "audio/*"
        "jpg", "jpeg", "png", "gif", "webp", "heic" -> "image/*"
        "pdf" -> "application/pdf"
        "apk" -> "application/vnd.android.package-archive"
        "zip" -> "application/zip"
        "rar" -> "application/vnd.rar"
        "7z" -> "application/x-7z-compressed"
        "txt" -> "text/plain"
        "json" -> "application/json"
        else -> "application/octet-stream"
    }

    /**
     * Opens a destination. A saved tree wins over the default folder, so a download that was
     * started into a picked folder keeps writing there after a pause or a reboot.
     */
    fun openNew(
        fileName: String,
        mime: String?,
        category: Category = Category.OTHER,
        treeUri: String? = null,
        host: String? = null,
        /** Extra folder under the usual one, used when a ZIP is unpacked beside itself. */
        subFolder: String? = null,
    ): TargetHandle {
        val safeName = sanitize(fileName)
        val type = mime ?: suggestedMime(safeName)
        if (treeUri != null) {
            openInTree(treeUri, safeName, type)?.let { return it }
            // The tree was revoked (folder deleted or permission removed); fall back quietly.
        }
        val folder = relativeFolder(category, host).let { base ->
            val sub = subFolder?.let { sanitize(it) }
            if (sub.isNullOrBlank()) base else "$base/$sub"
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            openMediaStore(safeName, type, folder)
        } else {
            openLegacyFile(safeName, folder)
        }
    }

    fun openExisting(location: String, mime: String?): TargetHandle? = runCatching {
        if (location.startsWith("content:")) {
            val uri = Uri.parse(location)
            val pfd = context.contentResolver.openFileDescriptor(uri, "rw") ?: return null
            val out = FileOutputStream(pfd.fileDescriptor)
            val name = queryDisplayName(uri) ?: "download"
            val base = ChannelTarget(out.channel) {
                runCatching { pfd.close() }
            }
            TargetHandle(
                // A MediaStore row stays hidden (IS_PENDING) between pause and resume. The
                // resumed file must be published on finish too, otherwise the download looks
                // complete while the file never appears in Downloads.
                target = PublishOnFinishTarget(
                    base = base,
                    targetLocation = location,
                    onFinish = { publish(uri) },
                    onDiscard = { runCatching { context.contentResolver.delete(uri, null, null) } },
                ),
                fileName = name,
                location = location,
                isPublic = true,
            )
        } else {
            val file = File(location)
            if (!file.exists()) return null
            TargetHandle(
                target = ChannelTarget(RandomAccessFile(file, "rw").channel) {},
                fileName = file.name,
                location = location,
                isPublic = true,
            )
        }
    }.getOrNull()

    fun discard(location: String?) {
        if (location == null) return
        runCatching {
            if (location.startsWith("content:")) {
                context.contentResolver.delete(Uri.parse(location), null, null)
            } else {
                File(location).delete()
            }
        }
    }

    /** Free bytes on the volume that holds the downloads folder. */
    fun freeSpaceBytes(): Long = runCatching {
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        dir.usableSpace.coerceAtLeast(0)
    }.getOrDefault(0L)

    fun publicFolderLabel(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "${Environment.DIRECTORY_DOWNLOADS}/${folderProvider().ifBlank { "Rakhsh" }}"
        } else {
            File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                folderProvider().ifBlank { "Rakhsh" },
            ).absolutePath
        }

    /**
     * Creates a file inside a tree the user granted. Returns null when the grant is gone,
     * so the caller can fall back to the default folder instead of failing the download.
     */
    private fun openInTree(treeUri: String, fileName: String, mime: String): TargetHandle? = runCatching {
        val tree = android.provider.DocumentsContract.buildDocumentUriUsingTree(
            Uri.parse(treeUri),
            android.provider.DocumentsContract.getTreeDocumentId(Uri.parse(treeUri)),
        )
        val created = android.provider.DocumentsContract.createDocument(
            context.contentResolver,
            tree,
            mime,
            uniqueNameInTree(Uri.parse(treeUri), tree, fileName),
        ) ?: return null

        val pfd = context.contentResolver.openFileDescriptor(created, "rw") ?: return null
        val out = java.io.FileOutputStream(pfd.fileDescriptor)
        val target = ChannelTarget(out.channel) { runCatching { pfd.close() } }
        TargetHandle(
            target = target,
            fileName = fileName,
            location = created.toString(),
            isPublic = true,
            treeUri = treeUri,
            treePath = created.toString(),
        )
    }.getOrNull()

    /**
     * SAF happily overwrites a name it already has, so ask for a fresh one.
     * Uses a plain document query, which works on every supported API level.
     */
    private fun uniqueNameInTree(treeUri: Uri, parent: Uri, fileName: String): String {
        val names = runCatching {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(
                treeUri,
                DocumentsContract.getDocumentId(parent),
            )
            context.contentResolver.query(
                children,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                buildSet {
                    while (cursor.moveToNext()) {
                        cursor.getString(0)?.let(::add)
                    }
                }
            }.orEmpty()
        }.getOrDefault(emptySet())

        if (fileName !in names) return fileName

        val base = fileName.substringBeforeLast('.', fileName)
        val ext = fileName.substringAfterLast('.', "")
        var counter = 1
        while (true) {
            val candidate = if (ext.isEmpty()) "$base ($counter)" else "$base ($counter).$ext"
            if (candidate !in names) return candidate
            counter++
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun openMediaStore(fileName: String, mime: String, folder: String): TargetHandle {
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(
                MediaStore.Downloads.RELATIVE_PATH,
                "${Environment.DIRECTORY_DOWNLOADS}/$folder",
            )
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values)
            ?: throw IOException("Could not create the file in Downloads")

        val pfd = runCatching { resolver.openFileDescriptor(uri, "rw") }.getOrNull()
        if (pfd == null) {
            // Do not leave an invisible half-created row behind if the file could not open.
            runCatching { resolver.delete(uri, null, null) }
            throw IOException("Could not open the new file")
        }

        val out = FileOutputStream(pfd.fileDescriptor)
        val target = ChannelTarget(out.channel) {
            runCatching { pfd.close() }
        }
        val pending = object : DownloadTarget by target {
            override fun finish() {
                target.finish()
                publish(uri)
            }

            override fun discard() {
                target.close()
                runCatching { resolver.delete(uri, null, null) }
            }
        }
        return TargetHandle(pending, fileName, uri.toString(), isPublic = true)
    }

    /** Flips a pending MediaStore entry to visible once every byte is on disk. */
    private fun publish(uri: Uri) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        if (uri.authority != MediaStore.AUTHORITY) return
        runCatching {
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            context.contentResolver.update(uri, done, null, null)
        }
    }

    private fun openLegacyFile(fileName: String, folderPath: String): TargetHandle {
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            folderPath,
        ).apply { if (!exists()) mkdirs() }

        val writable = dir.canWrite()
        val folder = if (writable) {
            dir
        } else {
            File(context.getExternalFilesDir(null), folderPath).apply { mkdirs() }
        }
        var file = File(folder, fileName)
        var counter = 1
        while (file.exists()) {
            val base = fileName.substringBeforeLast('.', fileName)
            val ext = fileName.substringAfterLast('.', "")
            val suffix = if (ext.isEmpty()) " ($counter)" else " ($counter).$ext"
            file = File(folder, "$base$suffix")
            counter++
        }
        return TargetHandle(
            target = ChannelTarget(RandomAccessFile(file, "rw").channel) {},
            fileName = file.name,
            location = file.absolutePath,
            isPublic = writable,
        )
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun queryDisplayName(uri: Uri): String? {
        val projection = arrayOf(MediaStore.Downloads.DISPLAY_NAME)
        return context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }

    private fun sanitize(name: String): String {
        val cleaned = name
            .replace(Regex("""[\\/:*?"<>|\u0000-\u001F]"""), "_")
            .trim()
            .trimStart('.')
        return cleaned.ifBlank { "download" }.take(180)
    }
}

/**
 * Wraps a destination opened for a resumed download and publishes the MediaStore row on
 * finish, so a file that was paused and continued appears in Downloads like a fresh one.
 */
private class PublishOnFinishTarget(
    private val base: DownloadTarget,
    private val targetLocation: String,
    private val onFinish: () -> Unit,
    private val onDiscard: () -> Unit,
) : DownloadTarget by base {

    override val location: String get() = targetLocation

    override fun reset(total: Long) = base.reset(total)

    override fun finish() {
        base.finish()
        onFinish()
    }

    override fun discard() {
        base.close()
        onDiscard()
    }
}

private class ChannelTarget(
    private val channel: FileChannel,
    private val onClose: () -> Unit,
) : DownloadTarget {

    @Volatile
    private var closed = false

    /** Kept in memory so a caller may still ask for the final size after the file is closed. */
    @Volatile
    private var cachedSize: Long = runCatching { channel.size() }.getOrDefault(0L)

    override val location: String get() = ""

    override fun writeAt(position: Long, data: ByteArray, offset: Int, length: Int) {
        if (closed) throw IOException("The destination file is closed")
        val buffer = ByteBuffer.wrap(data, offset, length)
        var cursor = position
        while (buffer.hasRemaining()) {
            val written = channel.write(buffer, cursor)
            if (written <= 0) throw IOException("Could not write to the destination file")
            cursor += written
        }
        cachedSize = maxOf(cachedSize, cursor)
    }

    override fun preallocate(total: Long) {
        if (closed || total <= 0) return
        if (channel.size() > total) {
            runCatching { channel.truncate(total) }
        }
        if (channel.size() < total) {
            channel.write(ByteBuffer.wrap(ByteArray(1)), total - 1)
        }
        cachedSize = total
    }

    override fun reset(total: Long) {
        if (closed) return
        // Throw away every byte from the failed attempt: a new plan writes the file from zero.
        runCatching { channel.truncate(0) }
        cachedSize = 0
        preallocate(total)
    }

    override fun size(): Long = cachedSize

    override fun finish() {
        if (closed) return
        closed = true
        runCatching { channel.force(true) }
        runCatching { channel.close() }
        onClose()
    }

    override fun close() {
        if (closed) return
        closed = true
        // Pausing or cancelling only hands the file back to the OS; the page cache keeps the
        // written bytes and the next resume reads them right back. Forcing a full fsync here
        // made every pause feel frozen for no benefit.
        runCatching { channel.close() }
        onClose()
    }

    override fun discard() = close()
}
