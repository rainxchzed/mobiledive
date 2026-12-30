package dev.rainxchzed.mobiledive

import android.app.Application
import dev.rainxchzed.mobiledive.di.accessibilityModule
import dev.rainxchzed.mobiledive.di.agentModule
import dev.rainxchzed.mobiledive.di.dataModule
import dev.rainxchzed.mobiledive.di.llmModule
import dev.rainxchzed.mobiledive.di.uiModule
import dev.rainxchzed.mobiledive.di.voiceModule
import dev.rainxchzed.mobiledive.voice.NotificationSounds
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class MobilediveApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val app = startKoin {
            androidContext(this@MobilediveApp)
            modules(accessibilityModule, dataModule, llmModule, agentModule, voiceModule, uiModule)
        }
        // No conversation is open yet, so a mute that is still there was left by a crash or a force stop.
        app.koin.get<NotificationSounds>().restore()
    }
}
