package dev.rainxchzed.mobiledive

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.rainxchzed.mobiledive.ui.navigation.AppNavigation
import dev.rainxchzed.mobiledive.ui.theme.MobilediveTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MobilediveTheme { AppNavigation() }
        }
    }
}
