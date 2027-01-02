package eu.clearsound.app

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import coil3.ImageLoader
import coil3.SingletonImageLoader
import eu.clearsound.app.player.ClearSoundPlaybackService
import eu.clearsound.app.player.FileCoverFetcher
import eu.clearsound.app.player.FileCoverKeyer
import eu.clearsound.app.ui.ArtistPictureFetcher
import eu.clearsound.app.ui.ArtistPictureKeyer
import eu.clearsound.app.ui.CoverFetcher
import eu.clearsound.app.ui.CoverKeyer
import eu.clearsound.app.ui.CoverLoader
import eu.clearsound.app.ui.PlaylistCoverFetcher
import eu.clearsound.app.ui.PlaylistCoverKeyer
import eu.clearsound.core.library.Library
import eu.clearsound.core.player.PlayerConnection
import kotlinx.coroutines.MainScope

class ClearSoundApp : Application(), SingletonImageLoader.Factory {
    val musicCheck by lazy { MusicCheck(Library.repository(this), SystemClock::elapsedRealtime) }

    /** The one that started last, until it stops. */
    var visible: ClearSoundActivity? = null

    /** Ends with the process. */
    val scope = MainScope()

    val player by lazy { PlayerConnection(this, ClearSoundPlaybackService::class.java, scope) }

    /** For the screens and for the notification. */
    val covers by lazy {
        CoverLoader(Library.repository(this), Library.tagReader(this), ::readImage)
    }

    private fun readImage(uri: String): ByteArray? = try {
        contentResolver.openInputStream(Uri.parse(uri))?.use { it.readBytes() }
    } catch (_: Exception) {
        null
    }

    override fun newImageLoader(context: Context): ImageLoader = ImageLoader.Builder(context)
        .components {
            add(CoverKeyer())
            add(CoverFetcher.Factory(covers))
            add(ArtistPictureKeyer())
            add(ArtistPictureFetcher.Factory(covers, ::readImage))
            add(FileCoverKeyer())
            add(FileCoverFetcher.Factory(Library.tagReader(this@ClearSoundApp)))
            add(PlaylistCoverKeyer())
            add(PlaylistCoverFetcher.Factory(covers))
        }
        .build()
}
