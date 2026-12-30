package dev.rainxchzed.mobiledive.ui.setup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.rainxchzed.mobiledive.accessibility.AccessibilityConnection
import dev.rainxchzed.mobiledive.data.SettingsRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SetupViewModel(private val settings: SettingsRepository, connection: AccessibilityConnection) : ViewModel() {
    val serviceOn = connection.service.map { it != null }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), connection.service.value != null)

    private val _finished = Channel<Unit>()
    val finished = _finished.receiveAsFlow()

    fun onFinish() {
        viewModelScope.launch {
            settings.finishSetup()
            _finished.send(Unit)
        }
    }
}
