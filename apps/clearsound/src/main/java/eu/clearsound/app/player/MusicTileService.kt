package eu.clearsound.app.player

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import eu.clearsound.app.ClearSoundApp
import eu.clearsound.app.ClearSoundActivity
import eu.clearsound.core.player.PlaybackService
import eu.clearsound.core.player.togglePlayback
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The tile in Android's quick settings: a tap plays on or pauses, a long press opens the app (see
 * the manifest). Highlighted while music plays. Just looking at it never starts the player.
 */
class MusicTileService : TileService() {
    /** Not of the tile: Android ends that as soon as the panel closes. */
    private val scope get() = (application as ClearSoundApp).scope
    private var following: Job? = null

    override fun onStartListening() {
        following?.cancel()
        following = scope.launch { PlaybackService.playing.collect(::show) }
    }

    override fun onStopListening() {
        following?.cancel()
    }

    override fun onDestroy() {
        following?.cancel()
        super.onDestroy()
    }

    private fun show(playing: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (playing) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }

    override fun onClick() {
        scope.launch {
            if (!togglePlayback(this@MusicTileService, ClearSoundPlaybackService::class.java)) openApp()
        }
    }

    // The other way does not exist before Android 14.
    @SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun openApp() {
        val app = Intent(this, ClearSoundActivity::class.java).setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, app, PendingIntent.FLAG_IMMUTABLE))
        } else {
            startActivityAndCollapse(app)
        }
    }
}
