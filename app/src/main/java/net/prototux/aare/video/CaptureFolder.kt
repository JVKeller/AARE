package net.prototux.aare.video

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import net.prototux.aare.DiagLog
import net.prototux.aare.Settings
import java.io.File

/**
 * Where car screenshots and recordings end up: AARE's own folder (no permission needed), or a
 * folder the user picked with the system's folder picker (a document tree AARE keeps access to,
 * no storage permission). Captures are written to AARE's folder first, then moved; if the move
 * fails (the folder was deleted, access was taken back), the file stays where it is.
 */
object CaptureFolder {
    /** The picked folder, or null for AARE's own. */
    fun chosen(context: Context): Uri? = Settings(context).captureFolder?.let(Uri::parse)

    /**
     * Keeps access to [tree] across restarts and makes it the folder; null goes back to AARE's own.
     * False if the folder's app won't let AARE keep access: the folder in use doesn't change.
     */
    fun choose(context: Context, tree: Uri?): Boolean {
        val settings = Settings(context)
        val resolver = context.contentResolver
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        if (tree != null) runCatching { resolver.takePersistableUriPermission(tree, flags) }.onFailure {
            DiagLog.add("car capture: can't keep access to the chosen folder (${it.javaClass.simpleName}: ${it.message})")
            return false
        }
        // Let go of the old folder, so AARE doesn't hold on to folders it no longer uses.
        settings.captureFolder?.let { old -> if (old != tree?.toString()) runCatching { resolver.releasePersistableUriPermission(Uri.parse(old), flags) } }
        settings.captureFolder = tree?.toString()
        return true
    }

    /** A short name for [tree], such as "Movies/AARE" (the path in its storage). */
    fun label(tree: Uri): String {
        val id = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return tree.toString()
        return id.substringAfter(':').ifEmpty { id.substringBefore(':') }
    }

    /**
     * Moves [file] to the picked folder, if there is one; call off the main thread. Returns where
     * it is now, for the log and the message: "<folder>/<name>", or the name in AARE's folder.
     */
    fun deliver(context: Context, file: File, mime: String): String {
        val tree = chosen(context) ?: return file.name
        return runCatching {
            val resolver = context.contentResolver
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val doc = DocumentsContract.createDocument(resolver, parent, mime, file.name) ?: error("the folder refused a new file")
            try {
                (resolver.openOutputStream(doc) ?: error("the folder gave no way to write")).use { out -> file.inputStream().use { it.copyTo(out) } }
            } catch (e: Exception) {
                runCatching { DocumentsContract.deleteDocument(resolver, doc) }
                throw e
            }
            file.delete()
            "${label(tree)}/${file.name}"
        }.getOrElse {
            DiagLog.add("car capture: couldn't save ${file.name} to the chosen folder (${it.javaClass.simpleName}: ${it.message}); it's in AARE's folder")
            file.name
        }
    }
}
