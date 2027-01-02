package eu.clearsound.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import eu.clearsound.app.lists.ImportViewModel
import eu.clearsound.app.player.OpenedFileViewModel
import eu.clearsound.core.design.ClearTheme
import eu.clearsound.core.library.Library

class ClearSoundActivity : ComponentActivity() {
    private val app get() = application as ClearSoundApp

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { ClearTheme { AppNavigation(app.player) } }
        // After rotation, or when started again from the recent apps, the file has been read already.
        val again = savedInstanceState != null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (!again) openFile(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFile(intent)
    }

    private fun openFile(intent: Intent) {
        val file = OpenPlaylistActivity.handedOn(intent, packageName) ?: return
        val import = ImportViewModel.of(this)::import
        ViewModelProvider(this)[OpenedFileViewModel::class.java]
            .take(file, OpenPlaylistActivity.isKnownPlaylist(intent), applicationContext.contentResolver, app.player, import)
    }

    override fun onStart() {
        super.onStart()
        app.visible = this
        app.musicCheck.onOpen()
        app.player.connect()
    }

    override fun onStop() {
        // When the app opens itself again, the new activity has the player already (chooseAfterRestart).
        if (app.visible === this) {
            app.visible = null
            app.player.release(restarts = isChangingConfigurations)
        }
        // Hearts and playlists only change while the app is open.
        if (!isChangingConfigurations) Library.repository(this).updateMirror()
        super.onStop()
    }
}
