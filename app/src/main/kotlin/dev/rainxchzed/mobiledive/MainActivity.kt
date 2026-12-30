package dev.rainxchzed.mobiledive

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.rainxchzed.mobiledive.ui.navigation.AppNavigation
import dev.rainxchzed.mobiledive.ui.theme.MobilediveTheme
import dev.rainxchzed.mobiledive.voice.Conversation
import dev.rainxchzed.mobiledive.voice.NotificationSounds
import org.koin.android.ext.android.inject

class MainActivity : ComponentActivity() {
    private val conversation: Conversation by inject()
    private val sounds: NotificationSounds by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MobilediveTheme { AppNavigation() }
        }
    }

    // The process can outlive a restore that was refused, so opening the app tries again.
    override fun onStart() {
        super.onStart()
        if (!conversation.state.value.open) sounds.restore()
    }
}
