package ir.rakhsh.dl.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract

/**
 * Opens the folder the app saves into.
 *
 * Android has no "open a folder in the file manager" intent, so a handful of shapes are
 * tried in order of how likely they are to land everywhere: the SAF tree the user granted,
 * the `Download/<folder>` document, and the public Download root. A document that we know
 * is missing is kept at the back of the queue so Files does not open on an error page.
 */
object DownloadsFolder {

    private const val AUTHORITY = "com.android.externalstorage.documents"
    private const val DIRECTORY_MIME = "vnd.android.document/directory"

    /** True when some app took over and showed the folder (or the picker pointing at it). */
    fun open(context: Context, treeUri: String, folder: String): Boolean {
        val candidates = candidates(context, treeUri, folder)
        for (uri in candidates) {
            if (launch(context, uri)) return true
        }

        // No directory handler at all: the storage picker still shows the same folder.
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        candidates.firstOrNull()?.let { picker.putExtra(DocumentsContract.EXTRA_INITIAL_URI, it) }
        return runCatching { context.startActivity(picker) }.isSuccess
    }

    /** Every plausible URI for the folder, best guess first, missing ones last. */
    internal fun candidates(context: Context, treeUri: String, folder: String): List<Uri> {
        val found = LinkedHashSet<Uri>()
        val name = folder.trim().trim('/')

        if (treeUri.isNotBlank()) {
            val tree = runCatching { Uri.parse(treeUri) }.getOrNull()
            val root = tree?.let {
                runCatching { DocumentsContract.getTreeDocumentId(it) }.getOrNull()
            }
            if (tree != null && root != null) {
                runCatching {
                    DocumentsContract.buildDocumentUriUsingTree(tree, root)
                }.getOrNull()?.let { found += it }
                if (name.isNotEmpty() && !root.endsWith(":$name")) {
                    runCatching {
                        DocumentsContract.buildDocumentUriUsingTree(tree, "$root/$name")
                    }.getOrNull()?.let { found += it }
                }
            }
        }

        if (name.isNotEmpty()) {
            found += DocumentsContract.buildDocumentUri(AUTHORITY, "primary:Download/$name")
        }
        found += DocumentsContract.buildDocumentUri(AUTHORITY, "primary:Download")
        found += DocumentsContract.buildDocumentUri(AUTHORITY, "primary:")

        // Documents that are certainly not there are dropped — launching one would only show
        // Files' "folder not found". Unknown (no permission to ask) keeps its place.
        val all = found.filterNotNull()
        val present = all.filter { exists(context, it) != false }
        return present.ifEmpty { all }
    }

    /**
     * DocumentsProviders answer a row query only for something that exists. `null` means
     * "cannot tell" (no permission to ask) and keeps the candidate in its place.
     */
    private fun exists(context: Context, uri: Uri): Boolean? = runCatching {
        context.contentResolver
            .query(uri, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)
            ?.use { it.count > 0 }
    }.getOrNull()

    private fun launch(context: Context, uri: Uri): Boolean {
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, DIRECTORY_MIME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(view) }.isSuccess
    }
}
