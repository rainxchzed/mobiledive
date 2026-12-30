package dev.rainxchzed.mobiledev

import android.app.Application
import dev.rainxchzed.mobiledev.di.accessibilityModule
import dev.rainxchzed.mobiledev.di.agentModule
import dev.rainxchzed.mobiledev.di.dataModule
import dev.rainxchzed.mobiledev.di.llmModule
import dev.rainxchzed.mobiledev.di.uiModule
import dev.rainxchzed.mobiledev.di.voiceModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class MobiledevApp : Application() {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@MobiledevApp)
            modules(accessibilityModule, dataModule, llmModule, agentModule, voiceModule, uiModule)
        }
    }
}
