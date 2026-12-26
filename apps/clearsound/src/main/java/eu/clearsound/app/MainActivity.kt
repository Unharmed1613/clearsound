package eu.clearsound.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import eu.clearsound.app.lists.ImportViewModel
import eu.clearsound.core.design.ClearTheme

class MainActivity : ComponentActivity() {
    private val app get() = application as ClearSoundApp

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { ClearTheme { AppNavigation(app.player) } }
        // After rotation, or when started again from the recent apps, the file has been read already.
        val again = savedInstanceState != null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (!again) importFile(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        importFile(intent)
    }

    private fun importFile(intent: Intent) {
        OpenPlaylistActivity.handedOn(intent, packageName)?.let(ImportViewModel.of(this)::import)
    }

    override fun onStart() {
        super.onStart()
        app.musicCheck.onOpen()
        app.player.connect()
    }

    override fun onStop() {
        app.player.release(restarts = isChangingConfigurations)
        super.onStop()
    }
}
