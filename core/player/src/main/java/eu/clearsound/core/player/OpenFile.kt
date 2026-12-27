package eu.clearsound.core.player

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.util.UUID

/** The id of a title that is no part of any library. */
const val FOREIGN_ID = -1L

private const val OPEN_FILE = "eu.clearsound.core.player.OPEN_FILE"
private const val KEY = "key"
private const val REQUEST = "request"

/**
 * Only this process knows it. The service is open to other apps, and a start command does not tell
 * who sent it.
 */
private val key = UUID.randomUUID().toString()

/** See [PlayerControl.playFile]. */
internal data class OpenFile(val file: Uri, val request: Long)

/**
 * The start command for the service. It carries the right to read the file, which then lasts as
 * long as the service and not only as long as the window the file was opened with.
 */
internal fun openFileIntent(context: Context, service: Class<out PlaybackService>, open: OpenFile): Intent =
    Intent(OPEN_FILE).setClass(context, service)
        .putExtra(KEY, key).putExtra(REQUEST, open.request)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        .apply { clipData = ClipData.newRawUri(null, open.file) }

/** Null for every other command, and for those of other apps. */
internal fun Intent.openFile(): OpenFile? {
    // Another app may have packed something that cannot be read here.
    val known = try {
        action == OPEN_FILE && getStringExtra(KEY) == key
    } catch (_: RuntimeException) {
        false
    }
    if (!known) return null
    val file = clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri ?: return null
    return OpenFile(file, getLongExtra(REQUEST, 0))
}

internal fun startOpenFile(context: Context, service: Class<out PlaybackService>, open: OpenFile) {
    val intent = openFileIntent(context, service, open)
    try {
        context.startService(intent)
    } catch (_: SecurityException) {
        // The other app gave no right to read the file. The service will say that it cannot be played.
        context.startService(intent.setFlags(0))
    }
}
