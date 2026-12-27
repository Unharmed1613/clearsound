package eu.clearsound.core.library.mirror

import android.net.Uri

/** What the app may do in its own folder. All answers are null or false if the folder or the right to it is gone. */
interface MirrorStore {
    /** Makes a new folder "clearsound" in [tree], never takes one that is there. Returns its document id. */
    suspend fun makeFolder(tree: Uri): String?

    /** Document ids of what lies in [folder]. */
    suspend fun list(tree: Uri, folder: String): Set<String>?

    /** An empty file; the storage may change [name] if it is taken. Returns its document id. */
    suspend fun create(tree: Uri, folder: String, name: String): String?
    suspend fun write(tree: Uri, file: String, text: String): Boolean

    /** Returns the new document id. */
    suspend fun rename(tree: Uri, file: String, name: String): String?
    suspend fun delete(tree: Uri, file: String): Boolean
}
