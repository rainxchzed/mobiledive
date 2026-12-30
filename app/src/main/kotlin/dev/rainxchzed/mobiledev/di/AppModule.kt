package dev.rainxchzed.mobiledev.di

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import dev.rainxchzed.mobiledev.accessibility.AccessibilityConnection
import dev.rainxchzed.mobiledev.accessibility.AccessibilityPhone
import dev.rainxchzed.mobiledev.accessibility.Gestures
import dev.rainxchzed.mobiledev.accessibility.ScreenReader
import dev.rainxchzed.mobiledev.accessibility.UiSettler
import dev.rainxchzed.mobiledev.agent.AgentRunner
import dev.rainxchzed.mobiledev.agent.Phone
import dev.rainxchzed.mobiledev.data.InstalledApps
import dev.rainxchzed.mobiledev.data.KeyVault
import dev.rainxchzed.mobiledev.data.SettingsRepository
import dev.rainxchzed.mobiledev.llm.ConnectionTest
import dev.rainxchzed.mobiledev.llm.LlmClientFactory
import dev.rainxchzed.mobiledev.llm.LlmHttp
import dev.rainxchzed.mobiledev.safety.PhoneFactsReader
import dev.rainxchzed.mobiledev.ui.bubble.BubbleController
import dev.rainxchzed.mobiledev.ui.debug.DebugRunner
import dev.rainxchzed.mobiledev.ui.debug.DebugViewModel
import dev.rainxchzed.mobiledev.ui.home.HomeViewModel
import dev.rainxchzed.mobiledev.ui.settings.BlockedAppsViewModel
import dev.rainxchzed.mobiledev.ui.settings.SettingsViewModel
import dev.rainxchzed.mobiledev.ui.setup.SetupViewModel
import dev.rainxchzed.mobiledev.voice.AndroidRecognizers
import dev.rainxchzed.mobiledev.voice.RecognitionLanguages
import dev.rainxchzed.mobiledev.voice.RecognizerFactory
import dev.rainxchzed.mobiledev.voice.ReleaseCue
import dev.rainxchzed.mobiledev.voice.Speaker
import dev.rainxchzed.mobiledev.voice.TalkSession
import dev.rainxchzed.mobiledev.voice.VoiceTimer
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val accessibilityModule = module {
    singleOf(::AccessibilityConnection)
    singleOf(::ScreenReader)
    singleOf(::UiSettler)
    singleOf(::Gestures)
    singleOf(::AccessibilityPhone) { bind<Phone>() }
}

val dataModule = module {
    single { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    single { PreferenceDataStoreFactory.create { androidContext().preferencesDataStoreFile("settings") } }
    singleOf(::InstalledApps)
    singleOf(::KeyVault)
    singleOf(::SettingsRepository)
}

val llmModule = module {
    single {
        HttpClient(OkHttp) {
            install(HttpTimeout) {
                connectTimeoutMillis = 15_000
                requestTimeoutMillis = 120_000
                socketTimeoutMillis = 120_000
            }
        }
    }
    singleOf(::LlmHttp)
    singleOf(::LlmClientFactory)
    singleOf(::ConnectionTest)
}

val agentModule = module {
    singleOf(::PhoneFactsReader)
    singleOf(::AgentRunner)
}

val voiceModule = module {
    singleOf(::VoiceTimer)
    singleOf(::ReleaseCue)
    singleOf(::Speaker)
    singleOf(::AndroidRecognizers) { bind<RecognizerFactory>() }
    singleOf(::TalkSession)
    singleOf(::RecognitionLanguages)
}

val uiModule = module {
    singleOf(::BubbleController)
    singleOf(::DebugRunner)
    viewModelOf(::DebugViewModel)
    viewModelOf(::HomeViewModel)
    viewModelOf(::SettingsViewModel)
    viewModelOf(::BlockedAppsViewModel)
    viewModelOf(::SetupViewModel)
}
