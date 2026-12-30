package dev.rainxchzed.mobiledev.ui.debug

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.rainxchzed.mobiledev.accessibility.AccessibilityConnection
import dev.rainxchzed.mobiledev.accessibility.ScreenReader
import dev.rainxchzed.mobiledev.data.DebugLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DebugState(
    val serviceConnected: Boolean = false,
    val countdown: Int = 0,
    val output: String = "",
)

sealed interface DebugAction {
    data object OnSnapshotClick : DebugAction
}

class DebugViewModel(
    connection: AccessibilityConnection,
    private val reader: ScreenReader,
) : ViewModel() {
    private val _state = MutableStateFlow(DebugState())
    val state = _state.asStateFlow()

    init {
        connection.service
            .onEach { service -> _state.update { it.copy(serviceConnected = service != null) } }
            .launchIn(viewModelScope)
    }

    fun onAction(action: DebugAction) {
        when (action) {
            DebugAction.OnSnapshotClick -> snapshotAfterCountdown()
        }
    }

    private fun snapshotAfterCountdown() {
        viewModelScope.launch {
            for (second in COUNTDOWN_SECONDS downTo 1) {
                _state.update { it.copy(countdown = second) }
                delay(1_000)
            }
            _state.update { it.copy(countdown = 0) }
            val text = withContext(Dispatchers.Default) { reader.capture()?.text } ?: "Service is off"
            DebugLog.screen { text }
            _state.update { it.copy(output = text) }
        }
    }

    private companion object {
        const val COUNTDOWN_SECONDS = 4
    }
}
