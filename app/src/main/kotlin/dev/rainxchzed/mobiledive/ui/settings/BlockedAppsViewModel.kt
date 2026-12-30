package dev.rainxchzed.mobiledive.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.rainxchzed.mobiledive.BuildConfig
import dev.rainxchzed.mobiledive.data.InstalledApp
import dev.rainxchzed.mobiledive.data.InstalledApps
import dev.rainxchzed.mobiledive.data.SettingsRepository
import dev.rainxchzed.mobiledive.safety.BlockedApps
import dev.rainxchzed.mobiledive.safety.SafetyRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AppRow(val app: InstalledApp, val blocked: Boolean, val locked: Boolean)

data class BlockedAppsState(
    val apps: List<InstalledApp> = emptyList(),
    val rules: SafetyRules = SafetyRules(),
    val query: String = "",
    val loading: Boolean = true,
) {
    val rows: List<AppRow>
        get() = apps.filter { it.label.contains(query.trim(), ignoreCase = true) }.map {
            val locked = BlockedApps.isAlwaysBlocked(it.packageName, BuildConfig.APPLICATION_ID)
            AppRow(it, blocked = locked || rules.blocks(it.packageName, it.label), locked = locked)
        }
}

sealed interface BlockedAppsAction {
    data class OnQueryChange(val value: String) : BlockedAppsAction
    data class OnToggle(val packageName: String, val blocked: Boolean) : BlockedAppsAction
}

class BlockedAppsViewModel(private val settings: SettingsRepository, private val installed: InstalledApps) : ViewModel() {
    private val _state = MutableStateFlow(BlockedAppsState())
    val state = _state.asStateFlow()

    init {
        settings.safety.onEach { rules -> _state.update { it.copy(rules = rules) } }.launchIn(viewModelScope)
        viewModelScope.launch {
            val rules = settings.safety.first()
            // Blocked apps come first, but a row keeps its place while the owner flips switches.
            val apps = withContext(Dispatchers.Default) {
                installed.launchable().sortedByDescending { rules.blocks(it.packageName, it.label) }
            }
            _state.update { it.copy(apps = apps, rules = rules, loading = false) }
        }
    }

    fun onAction(action: BlockedAppsAction) {
        when (action) {
            is BlockedAppsAction.OnQueryChange -> _state.update { it.copy(query = action.value) }
            is BlockedAppsAction.OnToggle -> viewModelScope.launch { settings.setBlocked(action.packageName, action.blocked) }
        }
    }
}
