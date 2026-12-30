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

enum class RenameResult { OK, UNCHANGED, MISSING, INVALID, FAILED }

/** The new location after a rename, so the database row can follow the file. */
data class RenameOutcome(
    val result: RenameResult,
    val fileName: String = "",
    val localPath: String? = null,
    val treeUri: String? = null,
    val treePath: String? = null,
)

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

    /**
     * The file itself as an external-storage document URI, passed along as the initial
     * selection so the folder opens at that exact file instead of at its first entry.
     */
    fun fileDocumentUri(context: Context, entity: DownloadEntity): Uri? {
        val ref = folderRef(context, entity) ?: return null
        val name = ref.fileName
        if (name.isBlank()) return null
        val docId = if (ref.relativePath.isBlank()) {
            "${ref.volume}:$name"
        } else {
            "${ref.volume}:${ref.relativePath}/$name"
        }
        return runCatching {
            DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, docId)
        }.getOrNull()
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
        if (!exists(context, entity)) return FileActionResult.Missing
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
     * Android has no single "reveal in folder" intent. The system file manager (DocumentsUI /
     * Files by Google) accepts a directory document URI together with the file's own document
     * URI as the initial selection, so the folder opens at the exact file and the user can tap
     * it there to install (an APK cannot be handed to the installer without
     * REQUEST_INSTALL_PACKAGES). File managers with their own browse action and a plain
     * absolute path are tried after that, and copying the path is the last resort.
     *
     * The document-picker fallback from older versions is gone on purpose: it returned the
     * file to Rakhsh instead of installing it, which made tapping the APK do nothing.
     */
    fun showInFolder(context: Context, entity: DownloadEntity): FileActionResult {
        if (!exists(context, entity)) return FileActionResult.Missing
        val fileDoc = fileDocumentUri(context, entity)
        val folders = folderCandidates(context, entity)

        // 1. DocumentsUI / Files by Google: the folder, with the file selected if we know it.
        // No URI grant is attached on purpose: file managers already have access to shared
        // storage, while an app without storage permission cannot grant an externalstorage
        // URI and startActivity throws SecurityException. That throw was why every attempt
        // fell through to "folder path copied".
        for (folder in folders) {
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(folder, DIRECTORY_MIME)
            if (fileDoc != null) {
                intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, fileDoc)
            }
            if (launch(context, intent)) return FileActionResult.Done
        }

        val absolute = absolutePath(context, entity)
        if (absolute != null) {
            // 2. File managers that accept an absolute path in their own browse action.
            for (intent in pathBrowsers(absolute)) {
                if (launch(context, intent)) return FileActionResult.Done
            }

            // 3. Legacy "resource/folder" views; harmless when no app claims them.
            val parent = File(absolute).parent
            if (parent != null) {
                val folderView = Intent(Intent.ACTION_VIEW)
                    .setDataAndType(Uri.fromFile(File(parent)), "resource/folder")
                if (launch(context, folderView)) return FileActionResult.Done
            }
        }

        return copyFolderPath(context, entity)
    }

    /** Every plausible document URI for the file's folder, most specific first. */
    private fun folderCandidates(context: Context, entity: DownloadEntity): List<Uri> {
        val found = LinkedHashSet<Uri>()
        folderDocumentUri(context, entity)?.let { found += it }

        // The tree grant may point elsewhere, while the file's actual path under shared
        // storage is still known; having both means one of them will land.
        val ref = folderRef(context, entity)
        val docId = ref?.let { folderDocumentId(it.relativePath, it.volume) }
        if (docId != null) {
            runCatching {
                found += DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, docId)
            }
        }
        return found.toList()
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
            // The created file's own document id tells us its real folder. Without it, the
            // tree root is the folder the download was written into (not its parent).
            val fileDocId = entity.treePath
                ?.let { runCatching { DocumentsContract.getDocumentId(Uri.parse(it)) }.getOrNull() }
            val treeDocId = treeUri?.let { runCatching { DocumentsContract.getTreeDocumentId(it) }.getOrNull() }
            if (treeUri != null) {
                val docId = fileDocId?.let { parentDocumentId(it) } ?: treeDocId
                if (docId != null) {
                    return runCatching {
                        DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    }.getOrNull()
                }
            }
        }

        val ref = folderRef(context, entity) ?: return null
        val docId = folderDocumentId(ref.relativePath, ref.volume) ?: return null
        return runCatching {
            DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, docId)
        }.getOrNull()
    }

    /**
     * Resolves the containing folder as (storage volume, folder path inside it, file name).
     * MediaStore rows know both the volume and the relative folder; plain file paths are
     * matched against the mounted storage roots, so an SD-card download resolves to that
     * card's volume instead of wrongly claiming "primary:".
     */
    private fun folderRef(context: Context, entity: DownloadEntity): FolderRef? {
        val path = entity.localPath ?: return null
        if (path.startsWith("content:")) {
            val uri = runCatching { Uri.parse(path) }.getOrNull() ?: return null
            val relative = relativePathOf(context, uri)?.trim('/') ?: return null
            val volume = mediaVolumeOf(context, uri)
            val name = displayNameOf(context, uri) ?: entity.fileName
            return FolderRef(volume = volume, relativePath = relative, fileName = name)
        }

        val file = File(path)
        val parent = file.parentFile ?: return null
        val match = storageRoots(context)
            .map { (root, volume) -> root to volume }
            .filter { (root, _) -> parent.absolutePath == root || parent.absolutePath.startsWith("$root/") }
            .maxByOrNull { (root, _) -> root.length }
            ?: return null
        val relative = parent.absolutePath
            .removePrefix(match.first)
            .trim('/')
        return FolderRef(volume = match.second, relativePath = relative, fileName = file.name)
    }

    /** "primary" for internal storage, or the SD-card volume id MediaStore/DocumentsUI use. */
    private fun mediaVolumeOf(context: Context, uri: Uri): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(MediaStore.MediaColumns.VOLUME_NAME),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val index = cursor.getColumnIndex(MediaStore.MediaColumns.VOLUME_NAME)
                        if (index >= 0) {
                            val volume = cursor.getString(index)?.takeIf { it.isNotBlank() }
                            if (volume != null) {
                                return if (volume == MediaStore.VOLUME_EXTERNAL_PRIMARY) "primary" else volume
                            }
                        }
                    }
                }
            }
        }
        val segment = runCatching { uri.pathSegments.firstOrNull() }.getOrNull()
        return when {
            segment == null || segment == "external" || segment == "external_primary" -> "primary"
            else -> segment
        }
    }

    /** Mounted shared-storage roots and the document-id volume they correspond to. */
    private fun storageRoots(context: Context): List<Pair<String, String>> {
        val roots = LinkedHashMap<String, String>()
        val primary = runCatching { android.os.Environment.getExternalStorageDirectory() }.getOrNull()
        if (primary != null) {
            roots[primary.absolutePath.trimEnd('/')] = "primary"
            runCatching { primary.canonicalPath.trimEnd('/') }.getOrNull()?.let { roots[it] = "primary" }
        }
        runCatching { context.getExternalFilesDirs(null) }.getOrNull()
            ?.filterNotNull()
            ?.forEach { dir ->
                // /storage/<volume>/Android/data/<pkg>/files -> /storage/<volume>
                val marker = "/Android/data/"
                val text = dir.absolutePath
                val cut = text.indexOf(marker)
                if (cut > 0) {
                    val root = text.substring(0, cut)
                    val isPrimary = primary != null &&
                        (root == primary.absolutePath || root == runCatching { primary.canonicalPath }.getOrNull())
                    val volume = if (isPrimary) "primary" else root.substringAfterLast('/')
                    roots.putIfAbsent(root, volume)
                }
            }
        return roots.map { it.key to it.value }
    }

    private data class FolderRef(val volume: String, val relativePath: String, val fileName: String)

    private fun copyFolderPath(context: Context, entity: DownloadEntity): FileActionResult {
        copy(context, locationLabel(context, entity))
        return FileActionResult.Copied
    }

    fun share(context: Context, entity: DownloadEntity): FileActionResult {
        if (!exists(context, entity)) return FileActionResult.Missing
        val uri = fileUri(context, entity) ?: providerUri(context, entity)
            ?: return FileActionResult.Missing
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

    /** Shares several finished files in one chooser; the missing ones are skipped. */
    fun shareMultiple(context: Context, entities: List<DownloadEntity>): FileActionResult {
        val existing = entities.filter { exists(context, it) }
        if (existing.isEmpty()) return FileActionResult.Missing
        val uris = existing.mapNotNull { fileUri(context, it) ?: providerUri(context, it) }
        if (uris.isEmpty()) return FileActionResult.Missing
        val mimes = existing.map { it.mimeType ?: StorageMime.forName(it.fileName) }.distinct()
        val mime = if (mimes.size == 1) mimes.first() else "*/*"

        val intent = Intent(Intent.ACTION_SEND_MULTIPLE)
            .setType(mime)
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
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

    // ---- renaming ---------------------------------------------------------

    /**
     * Renames a finished file in place. The storage shape decides the route: SAF renames
     * the document, MediaStore 29+ updates DISPLAY_NAME, and everything else is a plain
     * file rename on disk. The extension is kept when the user types only the base name.
     */
    fun rename(context: Context, entity: DownloadEntity, requested: String): RenameOutcome {
        if (!exists(context, entity)) return RenameOutcome(RenameResult.MISSING)
        val newName = normaliseNewName(requested, entity.fileName)
            ?: return RenameOutcome(RenameResult.INVALID)
        if (newName == entity.fileName) {
            return RenameOutcome(
                RenameResult.UNCHANGED,
                entity.fileName,
                entity.localPath,
                entity.treeUri,
                entity.treePath,
            )
        }

        // 1. SAF tree document: DocumentsContract renames and returns the new document URI.
        val treePath = entity.treePath
        if (!treePath.isNullOrBlank()) {
            val renamed = runCatching {
                val docUri = Uri.parse(treePath)
                DocumentsContract.renameDocument(context.contentResolver, docUri, newName)
            }.getOrNull()
            if (renamed != null) {
                return RenameOutcome(
                    RenameResult.OK,
                    newName,
                    entity.localPath,
                    entity.treeUri,
                    renamed.toString(),
                )
            }
        }

        val path = entity.localPath
        // 2. MediaStore row on Android 10+: the display name is ours to change.
        if (!path.isNullOrBlank() && path.startsWith("content:") &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        ) {
            val updated = runCatching {
                val values = android.content.ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, newName)
                }
                context.contentResolver.update(Uri.parse(path), values, null, null) > 0
            }.getOrDefault(false)
            if (updated) {
                return RenameOutcome(RenameResult.OK, newName, path, entity.treeUri, entity.treePath)
            }
        }

        // 3. Plain file (or a MediaStore row older than Android 10): rename on disk.
        val source = if (!path.isNullOrBlank() && !path.startsWith("content:")) {
            File(path)
        } else {
            realFile(context, entity)
        } ?: return RenameOutcome(RenameResult.FAILED)
        val parent = source.parentFile ?: return RenameOutcome(RenameResult.FAILED)
        val target = File(parent, newName)
        if (target.exists()) return RenameOutcome(RenameResult.FAILED)
        if (!runCatching { source.renameTo(target) }.getOrDefault(false)) {
            return RenameOutcome(RenameResult.FAILED)
        }
        return RenameOutcome(
            RenameResult.OK,
            newName,
            target.absolutePath,
            entity.treeUri,
            entity.treePath,
        )
    }

    /** Trims a typed name, rejects path separators, and keeps the original extension. */
    internal fun normaliseNewName(input: String, original: String): String? {
        val trimmed = input.trim().trim('.', ' ')
        if (trimmed.isEmpty()) return null
        if (trimmed.any { it == '/' || it == '\\' || it == ':' || it == '\u0000' }) return null
        if (trimmed == "." || trimmed == "..") return null
        val originalExt = original.substringAfterLast('.', "")
            .takeIf { original.contains('.') && it.isLengthInRange() }
        val typedExt = trimmed.substringAfterLast('.', "")
            .takeIf { trimmed.contains('.') && it.isLengthInRange() }
        return when {
            typedExt != null -> trimmed
            originalExt != null -> "$trimmed.$originalExt"
            else -> trimmed
        }
    }

    private fun String.isLengthInRange(): Boolean = length in 1..10 && all { it.isLetterOrDigit() }

    private fun copy(context: Context, text: String): FileActionResult {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return FileActionResult.NoApp
        clipboard.setPrimaryClip(ClipData.newPlainText("Rakhsh", text))
        return FileActionResult.Done
    }

    // ---- where the file is ------------------------------------------------

    /**
     * True when the finished file is still reachable on the device. All three storage
     * shapes are checked: the MediaStore row AND its resolved file, the SAF document
     * created in the picked tree, and a plain path on older releases.
     */
    fun exists(context: Context, entity: DownloadEntity): Boolean {
        val path = entity.localPath
        if (!path.isNullOrBlank()) {
            if (path.startsWith("content:")) {
                if (readableLocation(context, path)) return true
            } else if (File(path).exists()) {
                return true
            }
        }
        // A SAF download outlives its MediaStore row and is reachable through its tree document.
        val tree = entity.treePath
        if (!tree.isNullOrBlank() && readableLocation(context, tree)) return true
        // A MediaStore row whose file was moved still resolves through its relative path.
        if (!path.isNullOrBlank() && path.startsWith("content:") && realFile(context, entity) != null) {
            return true
        }
        return false
    }

    private fun readableLocation(context: Context, location: String): Boolean = runCatching {
        val uri = Uri.parse(location)
        if (uri.scheme == "file") File(uri.path.orEmpty()).exists() else context.readable(uri)
    }.getOrDefault(false)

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
internal fun folderDocumentId(relativePath: String, volume: String = "primary"): String? {
    val normalized = relativePath.trim('/')
    if (normalized.isBlank()) return null
    val folder = if (normalized.startsWith("Download")) {
        normalized
    } else {
        "Download/$normalized"
    }
    return "$volume:$folder"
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
