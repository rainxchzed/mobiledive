package dev.rainxchzed.mobiledev.di

import dev.rainxchzed.mobiledev.accessibility.AccessibilityConnection
import dev.rainxchzed.mobiledev.accessibility.ScreenReader
import dev.rainxchzed.mobiledev.ui.debug.DebugViewModel
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

val accessibilityModule = module {
    singleOf(::AccessibilityConnection)
    singleOf(::ScreenReader)
}

val uiModule = module {
    viewModelOf(::DebugViewModel)
}
