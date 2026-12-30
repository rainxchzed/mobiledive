package dev.rainxchzed.mobiledev.ui.home

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.rainxchzed.mobiledev.accessibility.AccessibilityConnection
import dev.rainxchzed.mobiledev.agent.AgentRunner
import dev.rainxchzed.mobiledev.agent.RunState
import dev.rainxchzed.mobiledev.data.AgentSettings
import dev.rainxchzed.mobiledev.data.Provider
import dev.rainxchzed.mobiledev.data.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

data class HomeState(
    val goal: String = "",
    val answer: String = "",
    val run: RunState = RunState(),
    val serviceOn: Boolean = true,
    val configured: Boolean = true,
) {
    val canRun: Boolean get() = goal.isNotBlank() && serviceOn && configured && !run.running
}

sealed interface HomeAction {
    data class OnGoalChange(val value: String) : HomeAction
    data class OnAnswerChange(val value: String) : HomeAction
    data object OnRunClick : HomeAction
    data object OnStopClick : HomeAction
    data object OnSendAnswerClick : HomeAction
}

class HomeViewModel(
    private val saved: SavedStateHandle,
    private val runner: AgentRunner,
    connection: AccessibilityConnection,
    settings: SettingsRepository,
) : ViewModel() {
    private data class Input(val goal: String, val answer: String = "")

    private val input = MutableStateFlow(Input(goal = saved[GOAL] ?: ""))

    val state = combine(input, runner.state, connection.service, settings.settings) { input, run, service, config ->
        HomeState(input.goal, input.answer, run, serviceOn = service != null, configured = config.isComplete())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState(goal = input.value.goal))

    fun onAction(action: HomeAction) {
        when (action) {
            is HomeAction.OnGoalChange -> {
                saved[GOAL] = action.value
                input.update { it.copy(goal = action.value) }
            }
            is HomeAction.OnAnswerChange -> input.update { it.copy(answer = action.value) }
            HomeAction.OnRunClick -> runner.start(input.value.goal)
            HomeAction.OnStopClick -> runner.stop()
            HomeAction.OnSendAnswerClick -> {
                runner.answer(input.value.answer)
                input.update { it.copy(answer = "") }
            }
        }
    }

    private fun AgentSettings.isComplete(): Boolean = when (provider) {
        Provider.ANTHROPIC -> provider in savedKeys
        Provider.OPENAI_COMPATIBLE -> compatibleUrl.isNotBlank() && compatibleModel.isNotBlank()
    }

    private companion object {
        const val GOAL = "goal"
    }
}
