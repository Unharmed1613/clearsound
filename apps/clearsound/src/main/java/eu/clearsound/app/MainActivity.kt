package eu.clearsound.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import eu.clearsound.core.design.ClearTheme
import eu.clearsound.core.design.LocalClearColors

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            ClearTheme {
                val c = LocalClearColors.current
                Box(Modifier.fillMaxSize().background(c.page), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.empty_library), color = c.body)
                }
            }
        }
    }
}
