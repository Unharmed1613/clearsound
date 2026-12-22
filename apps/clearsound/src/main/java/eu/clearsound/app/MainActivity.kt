package eu.clearsound.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import eu.clearsound.core.design.ClearTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { ClearTheme { AppNavigation() } }
    }

    override fun onStart() {
        super.onStart()
        (application as ClearSoundApp).musicCheck.onOpen()
    }
}
