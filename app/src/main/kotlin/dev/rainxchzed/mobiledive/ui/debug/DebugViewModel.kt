package dev.rainxchzed.mobiledive.ui.debug

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.rainxchzed.mobiledive.accessibility.AccessibilityConnection
import dev.rainxchzed.mobiledive.agent.AgentAction
import dev.rainxchzed.mobiledive.agent.GlobalKey
import dev.rainxchzed.mobiledive.agent.ScrollDirection
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DebugState(
    val serviceConnected: Boolean = false,
    val target: String = "",
    val text: String = "",
    val countdown: Int = 0,
    val output: String = "",
)

sealed interface DebugAction {
    data class OnTargetChange(val value: String) : DebugAction
    data class OnTextChange(val value: String) : DebugAction
    data object OnSnapshotClick : DebugAction
    data object OnTapClick : DebugAction
    data object OnLongPressClick : DebugAction
    data object OnTypeClick : DebugAction
    data class OnScrollClick(val direction: ScrollDirection) : DebugAction
    data class OnKeyClick(val key: GlobalKey) : DebugAction
    data object OnOpenAppClick : DebugAction
}

class DebugViewModel(
    connection: AccessibilityConnection,
    private val runner: DebugRunner,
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
            is DebugAction.OnTargetChange -> _state.update { it.copy(target = action.value) }
            is DebugAction.OnTextChange -> _state.update { it.copy(text = action.value) }
            DebugAction.OnSnapshotClick -> afterCountdown { runner.snapshot() }
            DebugAction.OnTapClick -> onTarget { AgentAction.Tap(it) }
            DebugAction.OnLongPressClick -> onTarget { AgentAction.LongPress(it) }
            DebugAction.OnTypeClick -> onTarget { AgentAction.Type(it, state.value.text) }
            is DebugAction.OnScrollClick -> onTarget { AgentAction.Scroll(it, action.direction) }
            is DebugAction.OnKeyClick -> onTarget { AgentAction.Press(action.key) }
            DebugAction.OnOpenAppClick -> onTarget { AgentAction.OpenApp(state.value.target) }
        }
    }

    private fun onTarget(action: (String) -> AgentAction) = afterCountdown { runner.run(state.value.target, action) }

    // The pause leaves time to switch to the app under test.
    private fun afterCountdown(block: suspend () -> String) {
        viewModelScope.launch {
            for (second in COUNTDOWN_SECONDS downTo 1) {
                _state.update { it.copy(countdown = second) }
                delay(1_000)
            }
            _state.update { it.copy(countdown = 0) }
            val output = block()
            _state.update { it.copy(output = output) }
        }
    }

    private companion object {
        const val COUNTDOWN_SECONDS = 4
    }
}
