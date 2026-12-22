package eu.clearsound.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import eu.clearsound.core.design.ClearTheme

class MainActivity : ComponentActivity() {
    private val app get() = application as ClearSoundApp

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { ClearTheme { AppNavigation(app.player) } }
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
