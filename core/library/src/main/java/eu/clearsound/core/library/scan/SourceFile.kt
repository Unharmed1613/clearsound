package eu.clearsound.core.library.scan

/** One audio file as the folder lists it. */
data class SourceFile(
    val documentId: String,
    val uri: String,
    /** Document id of the folder the file is in. */
    val parentPath: String,
    val name: String,
    val size: Long,
    val lastModified: Long?,
)
