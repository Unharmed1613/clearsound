package eu.clearsound.core.library.mirror

import android.net.Uri

/** Files in memory. [calls] says what was asked for, one word each and the name of the file. */
class FakeMirrorStore : MirrorStore {
    /** Text by document id. Folders are not in it. */
    val files = sortedMapOf<String, String>()
    val calls = mutableListOf<String>()
    var folder: String? = "p:Lists/clearsound"
    var isThere = true
    var isFull = false

    /** Runs before the file is written. */
    var beforeWriting: suspend () -> Unit = {}

    fun text(name: String) = files["$folder/$name"]
    fun names() = files.keys.map { it.substringAfterLast('/') }
    private fun call(what: String, id: String = "") { calls += "$what ${id.substringAfterLast('/')}".trim() }

    override suspend fun makeFolder(tree: Uri): String? = folder.also { call("makeFolder") }
    override suspend fun list(tree: Uri, folder: String): Set<String>? {
        call("list")
        return if (isThere) files.keys.toSet() else null
    }
    override suspend fun create(tree: Uri, folder: String, name: String): String {
        call("create", name)
        return free("$folder/$name").also { files[it] = "" }
    }
    override suspend fun write(tree: Uri, file: String, text: String): Boolean {
        call("write", file)
        beforeWriting()
        if (isFull || file !in files) return false
        files[file] = text
        return true
    }
    override suspend fun rename(tree: Uri, file: String, name: String): String? {
        call("rename", file)
        val text = files.remove(file) ?: return null
        return free("${file.substringBeforeLast('/')}/$name").also { files[it] = text }
    }
    override suspend fun delete(tree: Uri, file: String): Boolean {
        call("delete", file)
        return files.remove(file) != null
    }

    private fun free(id: String) = if (id !in files) id else "${id.substringBeforeLast('.')} (1).${id.substringAfterLast('.')}"
}
