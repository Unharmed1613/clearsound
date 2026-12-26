package eu.clearsound.app.player

import eu.clearsound.app.ClearSoundApp
import eu.clearsound.app.settings.keepsHistory
import eu.clearsound.app.ui.viewSettings
import eu.clearsound.core.library.Library
import eu.clearsound.core.player.PlaybackService
import eu.clearsound.core.player.TrackSource
import kotlinx.coroutines.flow.first

/** The player of clearsound: titles, tree and covers come from the library. */
class ClearSoundPlaybackService : PlaybackService() {
    override fun trackSource(): TrackSource = LibraryTrackSource(
        this, Library.repository(this), { (application as ClearSoundApp).covers.load(it) },
        keepsHistory = { keepsHistory(applicationContext.viewSettings).first() },
    )
}
