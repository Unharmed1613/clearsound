package eu.clearsound.app

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import coil3.ImageLoader
import coil3.SingletonImageLoader
import eu.clearsound.app.ui.CoverFetcher
import eu.clearsound.app.ui.CoverKeyer
import eu.clearsound.app.ui.CoverLoader
import eu.clearsound.core.library.Library

class ClearSoundApp : Application(), SingletonImageLoader.Factory {
    val musicCheck by lazy { MusicCheck(Library.repository(this), SystemClock::elapsedRealtime) }

    override fun newImageLoader(context: Context): ImageLoader {
        val covers = CoverLoader(Library.repository(this), Library.tagReader(this)) { uri ->
            try {
                contentResolver.openInputStream(Uri.parse(uri))?.use { it.readBytes() }
            } catch (_: Exception) {
                null
            }
        }
        return ImageLoader.Builder(context)
            .components {
                add(CoverKeyer())
                add(CoverFetcher.Factory(covers))
            }
            .build()
    }
}
