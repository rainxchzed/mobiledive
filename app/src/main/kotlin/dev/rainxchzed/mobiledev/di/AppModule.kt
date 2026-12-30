package dev.rainxchzed.mobiledev.di

import dev.rainxchzed.mobiledev.accessibility.AccessibilityConnection
import dev.rainxchzed.mobiledev.accessibility.AccessibilityPhone
import dev.rainxchzed.mobiledev.accessibility.Gestures
import dev.rainxchzed.mobiledev.accessibility.ScreenReader
import dev.rainxchzed.mobiledev.accessibility.UiSettler
import dev.rainxchzed.mobiledev.agent.Phone
import dev.rainxchzed.mobiledev.data.InstalledApps
import dev.rainxchzed.mobiledev.ui.debug.DebugRunner
import dev.rainxchzed.mobiledev.ui.debug.DebugViewModel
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
    singleOf(::InstalledApps)
}

val uiModule = module {
    singleOf(::DebugRunner)
    viewModelOf(::DebugViewModel)
}
