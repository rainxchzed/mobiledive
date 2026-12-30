package dev.rainxchzed.mobiledev.agent

import dev.rainxchzed.mobiledev.data.DebugLog
import dev.rainxchzed.mobiledev.data.SettingsRepository
import dev.rainxchzed.mobiledev.llm.LlmClientFactory
import dev.rainxchzed.mobiledev.llm.LlmError
import dev.rainxchzed.mobiledev.llm.TokenUsage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface UserPrompt {
    data class Question(val text: String) : UserPrompt
}

data class RunState(
    val id: Int = 0,
    val goal: String = "",
    val running: Boolean = false,
    val status: AgentStatus = AgentStatus.Idle,
    val steps: List<String> = emptyList(),
    val usage: TokenUsage = TokenUsage(),
    val prompt: UserPrompt? = null,
    val outcome: AgentOutcome? = null,
)

class AgentRunner(
    private val scope: CoroutineScope,
    private val phone: Phone,
    private val settings: SettingsRepository,
    private val clients: LlmClientFactory,
) {
    private val _state = MutableStateFlow(RunState())
    val state = _state.asStateFlow()

    private var job: Job? = null
    private var answer: CompletableDeferred<String>? = null

    @Synchronized
    fun start(goal: String) {
        if (goal.isBlank() || _state.value.running) return
        val id = _state.value.id + 1
        _state.value = RunState(id = id, goal = goal.trim(), running = true, status = AgentStatus.ReadingScreen)
        job = scope.launch {
            val outcome = try {
                execute(id, goal)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DebugLog.write(failure.stackTraceToString())
                AgentOutcome.Crashed
            }
            finish(id, outcome)
        }
    }

    @Synchronized
    fun stop() {
        if (!_state.value.running) return
        job?.cancel()
        finish(_state.value.id, AgentOutcome.Stopped)
    }

    fun answer(text: String) {
        answer?.complete(text)
    }

    fun dismissResult() = _state.update { if (it.running) it else it.copy(outcome = null) }

    private suspend fun execute(id: Int, goal: String): AgentOutcome {
        val config = settings.settings.first()
        val client = clients.create(config) ?: return AgentOutcome.Failed(LlmError.NotConfigured)
        return AgentLoop(phone, client, Host(id), config.maxSteps).run(goal)
    }

    private fun finish(id: Int, outcome: AgentOutcome) = updateRun(id) {
        it.copy(running = false, status = AgentStatus.Idle, prompt = null, outcome = outcome)
    }

    // A stopped run may still be unwinding, and its late updates must not touch the next one.
    private fun updateRun(id: Int, change: (RunState) -> RunState) =
        _state.update { if (it.id == id && it.running) change(it) else it }

    private inner class Host(private val id: Int) : AgentHost {
        override fun onStatus(status: AgentStatus) = updateRun(id) { it.copy(status = status) }

        override fun onUsage(usage: TokenUsage) = updateRun(id) { it.copy(usage = it.usage + usage) }

        override fun onStep(entry: String) {
            DebugLog.screen { entry }
            updateRun(id) { it.copy(steps = it.steps + entry) }
        }

        override suspend fun ask(question: String): String {
            val pending = CompletableDeferred<String>().also { answer = it }
            updateRun(id) { it.copy(prompt = UserPrompt.Question(question)) }
            return try {
                pending.await()
            } finally {
                updateRun(id) { it.copy(prompt = null) }
            }
        }
    }
}
