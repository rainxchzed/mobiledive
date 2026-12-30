package dev.rainxchzed.mobiledev

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.rainxchzed.mobiledev.ui.navigation.AppNavigation
import dev.rainxchzed.mobiledev.ui.theme.MobilediveTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MobilediveTheme { AppNavigation() }
        }
    }
}
