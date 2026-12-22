package eu.clearsound.core.library.rules

/** Android's own storage provider: internal storage, SD card and USB. */
const val LOCAL_AUTHORITY = "com.android.externalstorage.documents"

/** How a newly chosen folder relates to the music folders the app already has. */
sealed interface FolderCheck {
    data object New : FolderCheck
    data object NotLocal : FolderCheck
    data class Same(val documentId: String) : FolderCheck
    data class CoveredBy(val documentId: String) : FolderCheck
    data class Replaces(val documentIds: List<String>) : FolderCheck
}

fun checkFolder(authority: String, documentId: String, existing: List<String>): FolderCheck {
    if (authority != LOCAL_AUTHORITY) return FolderCheck.NotLocal
    if (documentId in existing) return FolderCheck.Same(documentId)
    existing.firstOrNull { documentId.isInsideFolder(it) }?.let { return FolderCheck.CoveredBy(it) }
    val inner = existing.filter { it.isInsideFolder(documentId) }
    return if (inner.isEmpty()) FolderCheck.New else FolderCheck.Replaces(inner)
}

internal fun String.isInsideFolder(folder: String): Boolean =
    this != folder && startsWith(if (folder.endsWith(':')) folder else "$folder/")
