package dev.rainxchzed.mobiledev.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import dev.rainxchzed.mobiledev.ui.debug.DebugRoot
import dev.rainxchzed.mobiledev.ui.home.HomeRoot
import dev.rainxchzed.mobiledev.ui.settings.BlockedAppsRoot
import dev.rainxchzed.mobiledev.ui.settings.SettingsRoot
import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

@Serializable
data object SettingsRoute

@Serializable
data object BlockedAppsRoute

@Serializable
data object DebugRoute

@Composable
fun AppNavigation() {
    val controller = rememberNavController()
    NavHost(navController = controller, startDestination = HomeRoute) {
        composable<HomeRoute> { HomeRoot(onOpenSettings = { controller.navigate(SettingsRoute) }) }
        composable<SettingsRoute> {
            SettingsRoot(
                onBack = controller::navigateUp,
                onOpenBlockedApps = { controller.navigate(BlockedAppsRoute) },
                onOpenDebug = { controller.navigate(DebugRoute) },
            )
        }
        composable<BlockedAppsRoute> { BlockedAppsRoot(onBack = controller::navigateUp) }
        composable<DebugRoute> { DebugRoot() }
    }
}
