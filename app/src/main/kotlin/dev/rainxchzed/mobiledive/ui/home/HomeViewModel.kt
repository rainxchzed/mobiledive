package dev.rainxchzed.mobiledive.ui.home

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.rainxchzed.mobiledive.accessibility.AccessibilityConnection
import dev.rainxchzed.mobiledive.agent.AgentRunner
import dev.rainxchzed.mobiledive.agent.RunState
import dev.rainxchzed.mobiledive.data.AgentSettings
import dev.rainxchzed.mobiledive.data.Provider
import dev.rainxchzed.mobiledive.data.SettingsRepository
import dev.rainxchzed.mobiledive.safety.Said
import dev.rainxchzed.mobiledive.voice.Conversation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

data class HomeState(
    val goal: String = "",
    val answer: String = "",
    val run: RunState = RunState(),
    val serviceOn: Boolean = true,
    val configured: Boolean = true,
    val talking: Boolean = false,
) {
    val canTalk: Boolean get() = serviceOn && configured
    val canRun: Boolean get() = goal.isNotBlank() && canTalk && !run.running
}

sealed interface HomeAction {
    data class OnGoalChange(val value: String) : HomeAction
    data class OnAnswerChange(val value: String) : HomeAction
    data object OnConversationClick : HomeAction
    data object OnRunClick : HomeAction
    data object OnStopClick : HomeAction
    data object OnSendAnswerClick : HomeAction
}

sealed interface HomeEvent {
    // The conversation goes on in the pill, over whatever app is open.
    data object LeaveApp : HomeEvent
}

class HomeViewModel(
    private val saved: SavedStateHandle,
    private val runner: AgentRunner,
    private val conversation: Conversation,
    connection: AccessibilityConnection,
    settings: SettingsRepository,
) : ViewModel() {
    private data class Input(val goal: String, val answer: String = "")

    private val input = MutableStateFlow(Input(goal = saved[GOAL] ?: ""))

    val state = combine(input, runner.state, connection.service, settings.settings, conversation.state) { input, run, service, config, talk ->
        HomeState(input.goal, input.answer, run, serviceOn = service != null, configured = config.isComplete(), talking = talk.open)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState(goal = input.value.goal))

    private val _events = Channel<HomeEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    fun onAction(action: HomeAction) {
        when (action) {
            is HomeAction.OnGoalChange -> {
                saved[GOAL] = action.value
                input.update { it.copy(goal = action.value) }
            }
            is HomeAction.OnAnswerChange -> input.update { it.copy(answer = action.value) }
            HomeAction.OnConversationClick -> if (state.value.talking) conversation.end() else talk()
            HomeAction.OnRunClick -> talk(input.value.goal)
            HomeAction.OnStopClick -> runner.stop()
            HomeAction.OnSendAnswerClick -> {
                runner.answer(Said(input.value.answer))
                input.update { it.copy(answer = "") }
            }
        }
    }

    private fun talk(goal: String? = null) {
        conversation.start(goal)
        _events.trySend(HomeEvent.LeaveApp)
    }

    private fun AgentSettings.isComplete(): Boolean = when (provider) {
        Provider.ANTHROPIC -> provider in savedKeys
        Provider.OPENAI_COMPATIBLE -> compatibleUrl.isNotBlank() && compatibleModel.isNotBlank()
    }

    private companion object {
        const val GOAL = "goal"
    }
}
