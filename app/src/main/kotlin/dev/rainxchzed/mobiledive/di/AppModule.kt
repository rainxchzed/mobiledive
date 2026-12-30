package dev.rainxchzed.mobiledive.di

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import dev.rainxchzed.mobiledive.accessibility.AccessibilityConnection
import dev.rainxchzed.mobiledive.accessibility.AccessibilityPhone
import dev.rainxchzed.mobiledive.accessibility.Gestures
import dev.rainxchzed.mobiledive.accessibility.ScreenReader
import dev.rainxchzed.mobiledive.accessibility.UiSettler
import dev.rainxchzed.mobiledive.agent.AgentRunner
import dev.rainxchzed.mobiledive.agent.Phone
import dev.rainxchzed.mobiledive.data.InstalledApps
import dev.rainxchzed.mobiledive.data.KeyVault
import dev.rainxchzed.mobiledive.data.SettingsRepository
import dev.rainxchzed.mobiledive.llm.ConnectionTest
import dev.rainxchzed.mobiledive.llm.LlmClientFactory
import dev.rainxchzed.mobiledive.llm.LlmHttp
import dev.rainxchzed.mobiledive.safety.PhoneFactsReader
import dev.rainxchzed.mobiledive.ui.bubble.BubbleController
import dev.rainxchzed.mobiledive.ui.debug.DebugRunner
import dev.rainxchzed.mobiledive.ui.debug.DebugViewModel
import dev.rainxchzed.mobiledive.ui.home.HomeViewModel
import dev.rainxchzed.mobiledive.ui.settings.BlockedAppsViewModel
import dev.rainxchzed.mobiledive.ui.settings.SettingsViewModel
import dev.rainxchzed.mobiledive.ui.setup.SetupViewModel
import dev.rainxchzed.mobiledive.voice.AndroidRecognizers
import dev.rainxchzed.mobiledive.voice.RecognitionLanguages
import dev.rainxchzed.mobiledive.voice.RecognizerFactory
import dev.rainxchzed.mobiledive.voice.ReleaseCue
import dev.rainxchzed.mobiledive.voice.Speaker
import dev.rainxchzed.mobiledive.voice.TalkSession
import dev.rainxchzed.mobiledive.voice.VoiceTimer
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
