package ir.rakhsh.dl.storage

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.FileProvider
import ir.rakhsh.dl.data.db.DownloadEntity
import java.io.File

/** Every way the app can hand a finished file to someone else. */
enum class FileAction {
    OPEN,
    OPEN_WITH,
    SHOW_IN_FOLDER,
    SHARE,
    COPY_PATH,
    COPY_LINK,
}

/** What actually happened, so the caller can explain the failure instead of doing nothing. */
sealed interface FileActionResult {
    data object Done : FileActionResult
    data object Missing : FileActionResult
    data object NoApp : FileActionResult

    /** Nothing could open the folder, so its path was copied instead. */
    data object Copied : FileActionResult

    /**
     * The file is an install package, which this app may not hand to the installer itself
     * (no REQUEST_INSTALL_PACKAGES), so its folder in the system file manager was opened.
     */
    data object OpenedFolder : FileActionResult
}

/**
 * One place that knows where a finished download lives and how to hand it to Android.
 *
 * Three storage shapes exist: a MediaStore row (`content://media/...`), a file inside a
 * user-picked SAF tree (`content://...documents/tree/...`), and a plain path on older
 * releases. Each needs a different URI, so screens should never build one themselves.
 */
object FileActions {

    private const val DIRECTORY_MIME = "vnd.android.document/directory"
    private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

    fun perform(context: Context, entity: DownloadEntity, action: FileAction): FileActionResult {
        return when (action) {
            FileAction.OPEN -> open(context, entity, chooser = false)
            FileAction.OPEN_WITH -> open(context, entity, chooser = true)
            FileAction.SHOW_IN_FOLDER -> showInFolder(context, entity)
            FileAction.SHARE -> share(context, entity)
            FileAction.COPY_PATH -> copy(context, locationLabel(context, entity))
            FileAction.COPY_LINK -> copy(context, entity.url)
        }
    }

    /** True for Android install packages (.apk), the only files the system installer takes. */
    fun isInstallPackage(entity: DownloadEntity): Boolean {
        val name = entity.fileName.lowercase()
        return name.endsWith(".apk") ||
            entity.mimeType?.lowercase() == "application/vnd.android.package-archive"
    }

    /**
     * True when the file cannot be opened directly and its folder must be shown instead:
     * an APK on Android 8+, where the installer requires REQUEST_INSTALL_PACKAGES.
     */
    fun needsFileManager(entity: DownloadEntity): Boolean =
        isInstallPackage(entity) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

    /** The folder holding the file, as a VIEW intent for the system file manager. */
    fun folderIntent(context: Context, entity: DownloadEntity): Intent? =
        folderDocumentUri(context, entity)?.let { folder ->
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(folder, DIRECTORY_MIME)
                .addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION,
                )
        }

    // ---- opening ----------------------------------------------------------

    /**
     * Hands the file to whatever app claims it.
     *
     * A MediaStore content URI is the normal route, but a few launchers (and the package
     * installer on some ROMs) only accept a FileProvider URI, so both are tried before the
     * user is told nothing could open it. The chooser is the last resort: it at least lets
     * them pick an app that will take the file.
     */
    fun open(context: Context, entity: DownloadEntity, chooser: Boolean): FileActionResult {
        // Android 8+ only lets apps that declare REQUEST_INSTALL_PACKAGES pass an APK to the
        // system installer, and that permission is not in the manifest (Myket rejects it).
        // So an APK opens in its folder instead: tapping it from there installs it through
        // the system file manager, which brings its own permission.
        if (needsFileManager(entity)) {
            val result = showInFolder(context, entity)
            return if (result is FileActionResult.Done) FileActionResult.OpenedFolder else result
        }

        val mime = entity.mimeType?.takeIf { it.isNotBlank() }
            ?: StorageMime.forName(entity.fileName)

        val targets = buildList {
            fileUri(context, entity)?.let { add(it) }
            // The same bytes through our own provider, for receivers that reject media URIs.
            providerUri(context, entity)?.let { add(it) }
        }
        if (targets.isEmpty()) return FileActionResult.Missing

        for (uri in targets) {
            val view = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

            if (!chooser && !context.canHandle(view)) continue
            val launched = launch(context, if (chooser) chooserOf(context, view) else view)
            if (launched) return FileActionResult.Done
        }

        // Nothing claimed the type. A chooser still lets the user pick something.
        if (!chooser) {
            val uri = targets.first()
            val view = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (launch(context, chooserOf(context, view))) return FileActionResult.Done
        }

        return FileActionResult.NoApp
    }

    /**
     * Opens the folder that holds the file.
     *
     * Android has no single "reveal in folder" intent, so four shapes are tried in order of
     * how well they land on a real file manager: the folder as a document, the system picker
     * pointed at that folder, the same folder through the file managers that publish their
     * own browse action, and finally copying the path so the user can paste it.
     */
    fun showInFolder(context: Context, entity: DownloadEntity): FileActionResult {
        val folder = folderDocumentUri(context, entity)
        val absolute = absolutePath(context, entity)

        // 1. DocumentsUI / Files by Google: a folder URI with the directory type.
        if (folder != null) {
            folderIntent(context, entity)?.let { intent ->
                if (launch(context, intent)) return FileActionResult.Done
            }

            // 2. The standard storage picker, opened at the folder instead of its root.
            val picker = Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
                .putExtra(DocumentsContract.EXTRA_INITIAL_URI, folder)
            if (launch(context, picker)) return FileActionResult.Done
        }

        // 3. File managers that accept an absolute path in their own browse action.
        if (absolute != null) {
            for (intent in pathBrowsers(absolute)) {
                if (launch(context, intent)) return FileActionResult.Done
            }
        }

        return copyFolderPath(context, entity)
    }

    /** Browse intents published by the file managers people actually install. */
    private fun pathBrowsers(path: String): List<Intent> {
        val parent = File(path).parent ?: path
        return listOf(
            Intent("com.mixplorer.ACTION_OPEN_FOLDER").putExtra("path", parent),
            Intent("nextapp.fx.action.BROWSE").putExtra("nextapp.fx.extra.PATH", parent),
            Intent("com.amaze.filemanager.OPEN_FOLDER").putExtra("path", parent),
        )
    }

    private fun chooserOf(context: Context, target: Intent): Intent =
        Intent.createChooser(target, context.getString(ir.rakhsh.dl.R.string.open_with))

    /** True when an activity can actually take this intent; Android 11+ needs the queries block. */
    private fun Context.canHandle(intent: Intent): Boolean =
        runCatching { packageManager.queryIntentActivities(intent, 0).isNotEmpty() }
            .getOrDefault(false)

    private fun launch(context: Context, intent: Intent): Boolean = runCatching {
        context.startActivity(intent.newTaskIfNeeded(context))
        true
    }.getOrDefault(false)

    /** Our own provider URI for the real file, used when a receiver refuses the media URI. */
    fun providerUriFor(context: Context, entity: DownloadEntity): Uri? = providerUri(context, entity)

    /** Our own provider URI for the real file, used when a receiver refuses the media URI. */
    private fun providerUri(context: Context, entity: DownloadEntity): Uri? {
        val file = realFile(context, entity) ?: return null
        return runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        }.getOrNull()
    }

    /**
     * The file on disk, resolved from the MediaStore row when the row only has a content URI.
     * Callers treat a null as "not reachable", never as "does not exist".
     */
    fun realFile(context: Context, entity: DownloadEntity): File? {
        val path = entity.localPath ?: return null
        if (!path.startsWith("content:")) return File(path).takeIf { it.exists() }

        val uri = runCatching { Uri.parse(path) }.getOrNull() ?: return null
        val relative = relativePathOf(context, uri) ?: return null
        val name = displayNameOf(context, uri) ?: entity.fileName
        val folder = File(android.os.Environment.getExternalStorageDirectory(), relative.trimEnd('/'))
        return File(folder, name).takeIf { it.exists() }
    }

    /** The absolute path for file managers that want one, resolved through MediaStore. */
    fun absolutePath(context: Context, entity: DownloadEntity): String? {
        val path = entity.localPath ?: return null
        if (!path.startsWith("content:")) return path
        return realFile(context, entity)?.absolutePath
    }

    private fun displayNameOf(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index) else null
            } else {
                null
            }
        }
    }.getOrNull()

    /** The file's own folder as a document URI, whichever storage shape it came from. */
    fun folderDocumentUri(context: Context, entity: DownloadEntity): Uri? {
        val tree = entity.treeUri
        if (!tree.isNullOrBlank()) {
            val treeUri = runCatching { Uri.parse(tree) }.getOrNull()
            val docId = entity.treePath
                ?.let { runCatching { DocumentsContract.getDocumentId(Uri.parse(it)) }.getOrNull() }
                ?: treeUri?.let { runCatching { DocumentsContract.getTreeDocumentId(it) }.getOrNull() }
            if (treeUri != null && docId != null) {
                return runCatching {
                    DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocumentId(docId))
                }.getOrNull()
            }
        }

        val path = entity.localPath ?: return null
        val relative = if (path.startsWith("content:")) {
            relativePathOf(context, Uri.parse(path))
        } else {
            runCatching {
                val root = android.os.Environment.getExternalStorageDirectory()
                File(path).parentFile?.relativeTo(root)?.path
            }.getOrNull()
        }

        val docId = folderDocumentId(relative.orEmpty()) ?: return null
        return runCatching {
            DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, docId)
        }.getOrNull()
    }

    private fun copyFolderPath(context: Context, entity: DownloadEntity): FileActionResult {
        copy(context, locationLabel(context, entity))
        return FileActionResult.Copied
    }

    fun share(context: Context, entity: DownloadEntity): FileActionResult {
        val uri = fileUri(context, entity) ?: return FileActionResult.Missing
        val path = entity.localPath.orEmpty()
        if (!path.startsWith("content:") && !File(path).exists()) return FileActionResult.Missing
        val mime = entity.mimeType ?: StorageMime.forName(entity.fileName)

        val intent = Intent(Intent.ACTION_SEND)
            .setType(mime)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return try {
            context.startActivity(
                Intent.createChooser(intent, context.getString(ir.rakhsh.dl.R.string.action_share_file))
                    .newTaskIfNeeded(context),
            )
            FileActionResult.Done
        } catch (_: ActivityNotFoundException) {
            FileActionResult.NoApp
        }
    }

    private fun copy(context: Context, text: String): FileActionResult {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return FileActionResult.NoApp
        clipboard.setPrimaryClip(ClipData.newPlainText("Rakhsh", text))
        return FileActionResult.Done
    }

    // ---- where the file is ------------------------------------------------

    fun exists(context: Context, entity: DownloadEntity): Boolean {
        val path = entity.localPath ?: return false
        return if (path.startsWith("content:")) {
            runCatching {
                context.contentResolver.openAssetFileDescriptor(Uri.parse(path), "r")?.use { true }
                    ?: false
            }.getOrDefault(false)
        } else {
            File(path).exists()
        }
    }

    fun fileUri(context: Context, entity: DownloadEntity): Uri? {
        val path = entity.localPath ?: return null
        if (path.startsWith("content:")) return runCatching { Uri.parse(path) }.getOrNull()
        return runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.files", File(path))
        }.getOrNull()
    }

    /** A readable location such as "Download/Rakhsh/Video" or the raw path for odd URIs. */
    fun locationLabel(context: Context, entity: DownloadEntity): String {
        entity.treePath?.takeIf { it.isNotBlank() }?.let { treePath ->
            runCatching {
                val docId = DocumentsContract.getDocumentId(Uri.parse(treePath))
                docId.substringAfter(':')
            }.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
        }
        val path = entity.localPath ?: return entity.fileName
        if (path.startsWith("content:")) {
            relativePathOf(context, Uri.parse(path))?.let { return it.trimEnd('/') }
            return "Download"
        }
        return path
    }

    private fun relativePathOf(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(MediaStore.MediaColumns.RELATIVE_PATH),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                if (index >= 0) cursor.getString(index) else null
            } else {
                null
            }
        }
    }.getOrNull()

    private fun Intent.newTaskIfNeeded(context: Context): Intent {
        if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return this
    }

    /** MIME for a name, used when a download never recorded one. */
    object StorageMime {
        fun forName(fileName: String): String = when (fileName.substringAfterLast('.', "").lowercase()) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            "flv" -> "video/x-flv"
            "ts" -> "video/mp2t"
            "3gp" -> "video/3gpp"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "ogg", "opus" -> "audio/ogg"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "heic" -> "image/heic"
            "svg" -> "image/svg+xml"
            "pdf" -> "application/pdf"
            "apk", "apks", "xapk" -> "application/vnd.android.package-archive"
            "zip" -> "application/zip"
            "rar" -> "application/vnd.rar"
            "7z" -> "application/x-7z-compressed"
            "tar" -> "application/x-tar"
            "gz" -> "application/gzip"
            "epub" -> "application/epub+zip"
            "txt" -> "text/plain"
            "json" -> "application/json"
            "html", "htm" -> "text/html"
            "doc", "docx" ->
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xls", "xlsx" ->
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "ppt", "pptx" ->
                "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "m3u8" -> "application/vnd.apple.mpegurl"
            "mpd" -> "application/dash+xml"
            else -> "application/octet-stream"
        }
    }
}

/**
 * Turns a storage-relative folder ("Download/Rakhsh/Video", "Document/Books") into the
 * document id DocumentsUI wants ("primary:Download/Rakhsh/Video"). Pure string work, so it
 * is unit-testable without an Android device.
 */
internal fun folderDocumentId(relativePath: String): String? {
    val normalized = relativePath.trim('/')
    if (normalized.isBlank()) return null
    return if (normalized.startsWith("Download")) {
        "primary:$normalized"
    } else {
        "primary:Download/$normalized"
    }
}

/** Steps one folder up inside a document id; the volume root stays at "primary:". */
internal fun parentDocumentId(docId: String): String {
    val volume = docId.substringBefore(':', "")
    val path = docId.substringAfter(':', docId)
    val parent = path.substringBeforeLast('/', "")
    return if (parent.isBlank()) "$volume:" else "$volume:$parent"
}

/** Kept so the notification code can build the same intent without duplicating rules. */
fun buildOpenFileIntent(context: Context, location: String, mimeType: String?, openFile: Boolean): Intent? {
    if (!openFile) return null
    val entity = DownloadEntity(
        url = "",
        fileName = location.substringAfterLast('/'),
        mimeType = mimeType,
        localPath = location,
    )
    // The media URI is the normal route, but a stale row or a picky receiver needs the file
    // itself; the readable one wins.
    val uri = listOfNotNull(
        FileActions.fileUri(context, entity),
        FileActions.providerUriFor(context, entity),
    ).firstOrNull { candidate -> context.readable(candidate) } ?: return null

    return Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, mimeType ?: FileActions.StorageMime.forName(entity.fileName))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
}

/** True when this URI can actually be opened for reading by us right now. */
internal fun Context.readable(uri: Uri): Boolean = runCatching {
    if (uri.scheme == "file") {
        File(uri.path.orEmpty()).exists()
    } else {
        contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
    }
}.getOrDefault(false)
