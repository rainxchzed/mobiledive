package dev.rainxchzed.mobiledive.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import dev.rainxchzed.mobiledive.data.SettingsRepository
import dev.rainxchzed.mobiledive.ui.debug.DebugRoot
import dev.rainxchzed.mobiledive.ui.home.HomeRoot
import dev.rainxchzed.mobiledive.ui.settings.BlockedAppsRoot
import dev.rainxchzed.mobiledive.ui.settings.SettingsRoot
import dev.rainxchzed.mobiledive.ui.setup.SetupRoot
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

@Serializable
data object SetupRoute

@Serializable
data object HomeRoute

@Serializable
data object SettingsRoute

@Serializable
data object BlockedAppsRoute

@Serializable
data object DebugRoute

@Composable
fun AppNavigation(settings: SettingsRepository = koinInject()) {
    val setupDone by produceState<Boolean?>(null) { value = settings.setupDone.first() }
    val start: Any = if (setupDone ?: return) HomeRoute else SetupRoute
    val controller = rememberNavController()
    NavHost(navController = controller, startDestination = start) {
        composable<SetupRoute> {
            SetupRoot(onDone = { controller.navigate(HomeRoute) { popUpTo<SetupRoute> { inclusive = true } } })
        }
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
