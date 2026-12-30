package dev.rainxchzed.mobiledive

import android.app.Application
import dev.rainxchzed.mobiledive.di.accessibilityModule
import dev.rainxchzed.mobiledive.di.agentModule
import dev.rainxchzed.mobiledive.di.dataModule
import dev.rainxchzed.mobiledive.di.llmModule
import dev.rainxchzed.mobiledive.di.uiModule
import dev.rainxchzed.mobiledive.di.voiceModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class MobilediveApp : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@MobilediveApp)
            modules(accessibilityModule, dataModule, llmModule, agentModule, voiceModule, uiModule)
        }
    }
}
