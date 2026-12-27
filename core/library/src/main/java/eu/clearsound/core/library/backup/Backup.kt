package eu.clearsound.core.library.backup

/** What a music file is known by. [title] is empty if nobody knows it any more; [size] and [durationMs] are 0 if unknown. */
data class BackupFile(
    val documentId: String, val title: String, val artists: List<String>, val album: String, val size: Long, val durationMs: Long,
)

/** What the user has made of the library, without any music. Numbers name places in [files]. [settings]: Boolean or String. */
data class Backup(
    val createdAt: Long,
    val files: List<BackupFile> = emptyList(),
    val favorites: List<TimedFile> = emptyList(),
    val artists: List<TimedName> = emptyList(),
    /** By their groupKey. */
    val albums: List<TimedName> = emptyList(),
    val playlists: List<BackupPlaylist> = emptyList(),
    val plays: List<BackupPlay> = emptyList(),
    val settings: Map<String, Any> = emptyMap(),
)

data class TimedFile(val file: Int, val at: Long)
data class TimedName(val name: String, val at: Long)
data class BackupPlaylist(val name: String, val createdAt: Long, val files: List<Int>)
data class BackupPlay(val file: Int, val at: Long, val origin: String?)
