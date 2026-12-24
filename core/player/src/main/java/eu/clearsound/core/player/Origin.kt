package eu.clearsound.core.player

import android.os.Bundle
import androidx.media3.common.MediaItem

/** Where a list comes from, for example an album. Only the app knows what the text means. Also the key of the session extra. */
internal const val ORIGIN = "eu.clearsound.core.player.ORIGIN"

/** Carried by the first title of a new list, so the list and its origin change in one step. */
internal val MediaItem.origin: String? get() = mediaMetadata.extras?.getString(ORIGIN)

internal fun MediaItem.withOrigin(origin: String?): MediaItem = withExtras { putString(ORIGIN, origin) }

/** The bare ids that a controller sends; the service fills in the titles. */
internal fun PlayRequest.toItems(): List<MediaItem> = ids.mapIndexed { i, id ->
    val item = MediaItem.Builder().setMediaId("$id")
    if (i == 0 && origin != null) {
        val extras = Bundle().apply { putString(ORIGIN, origin) }
        item.setRequestMetadata(MediaItem.RequestMetadata.Builder().setExtras(extras).build())
    }
    item.build()
}

/** The origin sent along by [toItems]. */
internal fun List<MediaItem>.requestedOrigin(): String? = firstOrNull()?.requestMetadata?.extras?.getString(ORIGIN)
