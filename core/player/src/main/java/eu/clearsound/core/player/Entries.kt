package eu.clearsound.core.player

import android.os.Bundle
import androidx.media3.common.MediaItem

private const val ENTRY = "eu.clearsound.core.player.ENTRY"
private const val QUEUED = "eu.clearsound.core.player.QUEUED"

/**
 * One place in the current list. The same title may be in it twice, and indices shift, so this
 * number is what tells entries apart. Null until the player has numbered the title.
 */
internal val MediaItem.entry: Long?
    get() = mediaMetadata.extras?.takeIf { it.containsKey(ENTRY) }?.getLong(ENTRY)

/** Queued by hand: plays once, right after the current title, and then leaves the list. */
internal val MediaItem.isQueued: Boolean get() = mediaMetadata.extras?.getBoolean(QUEUED) == true

internal fun MediaItem.asEntry(entry: Long, queued: Boolean = isQueued): MediaItem = withExtras {
    putLong(ENTRY, entry)
    putBoolean(QUEUED, queued)
}

/** The mark alone, for a saved list whose entries get new numbers. */
internal fun MediaItem.withQueued(queued: Boolean): MediaItem = withExtras { putBoolean(QUEUED, queued) }

/** Everything else in the extras stays. */
internal fun MediaItem.withExtras(change: Bundle.() -> Unit): MediaItem {
    val extras = Bundle(mediaMetadata.extras ?: Bundle.EMPTY).apply(change)
    return buildUpon().setMediaMetadata(mediaMetadata.buildUpon().setExtras(extras).build()).build()
}
