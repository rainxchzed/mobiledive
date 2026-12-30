package dev.rainxchzed.mobiledive.agent

import dev.rainxchzed.mobiledive.data.DebugLog
import dev.rainxchzed.mobiledive.data.SettingsRepository
import dev.rainxchzed.mobiledive.llm.LlmClient
import dev.rainxchzed.mobiledive.llm.LlmClientFactory
import dev.rainxchzed.mobiledive.llm.LlmError
import dev.rainxchzed.mobiledive.llm.LlmRequest
import dev.rainxchzed.mobiledive.llm.LlmResult
import dev.rainxchzed.mobiledive.llm.TokenUsage
import dev.rainxchzed.mobiledive.safety.Confirmation
import dev.rainxchzed.mobiledive.safety.Decision
import dev.rainxchzed.mobiledive.safety.PhoneFactsReader
import dev.rainxchzed.mobiledive.safety.SafetyGuard
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlin.time.measureTimedValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface UserPrompt {
    data class Question(val text: String) : UserPrompt
    data class Confirm(val confirmation: Confirmation) : UserPrompt
}

data class RunState(
    val id: Int = 0,
    val goal: String = "",
    val running: Boolean = false,
    val paused: Boolean = false,
    val status: AgentStatus = AgentStatus.Idle,
    val steps: List<String> = emptyList(),
    val usage: TokenUsage = TokenUsage(),
    val prompt: UserPrompt? = null,
    val outcome: AgentOutcome? = null,
    val endedAt: TimeMark? = null,
)

class AgentRunner(
    private val scope: CoroutineScope,
    private val phone: Phone,
    private val settings: SettingsRepository,
    private val clients: LlmClientFactory,
    private val facts: PhoneFactsReader,
) {
    private val _state = MutableStateFlow(RunState())
    val state = _state.asStateFlow()

    // Short lines to speak while the task goes on.
    private val _sayings = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val sayings = _sayings.asSharedFlow()

    private var job: Job? = null
    private var answer: CompletableDeferred<String>? = null
    private var decision: CompletableDeferred<Decision>? = null
    private var corrections = MutableStateFlow(emptyList<String>())

    // Lets the owner say "the first one" about what the last task found.
    private var earlier = emptyList<RunState>()

    @Synchronized
    fun start(goal: String) {
        if (goal.isBlank() || _state.value.running) return
        val id = _state.value.id + 1
        earlier = (earlier + _state.value).filter { run -> run.endedAt?.let { it.elapsedNow() < MEMORY } == true }.takeLast(MAX_EARLIER)
        val host = Host(id)
        corrections = host.corrections
        _state.value = RunState(id = id, goal = goal.trim(), running = true, status = AgentStatus.ReadingScreen)
        job = scope.launch {
            val outcome = try {
                execute(goal, host)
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

    fun decide(answer: Decision) {
        decision?.complete(answer)
    }

    // The current action still finishes. Nothing new starts until resume or correct.
    fun pause() = setPaused(true)

    fun resume() = setPaused(false)

    fun correct(text: String) {
        corrections.update { it + text }
        resume()
    }

    private fun setPaused(paused: Boolean) = _state.update { if (it.running) it.copy(paused = paused) else it }

    private suspend fun execute(goal: String, host: Host): AgentOutcome {
        val config = settings.settings.first()
        val client = clients.create(config) ?: return AgentOutcome.Failed(LlmError.NotConfigured)
        val guard = SafetyGuard(settings.safety.first(), facts.read())
        return AgentLoop(phone, timed(client), host, guard, config.maxSteps, earlier.map(::past)).run(goal)
    }

    private fun past(run: RunState) = PastTask(
        run.goal,
        when (val outcome = run.outcome) {
            is AgentOutcome.Finished -> outcome.summary
            AgentOutcome.Stopped -> "the owner stopped it"
            else -> "it wasn't finished"
        },
    )

    private fun timed(client: LlmClient) = object : LlmClient {
        override suspend fun next(request: LlmRequest): LlmResult {
            val (result, time) = measureTimedValue { client.next(request) }
            DebugLog.write("Timing, model: ${time.inWholeMilliseconds} ms, ${result.usage.output} tokens out")
            return result
        }
    }

    private fun finish(id: Int, outcome: AgentOutcome) = updateRun(id) {
        it.copy(running = false, paused = false, status = AgentStatus.Idle, prompt = null, outcome = outcome, endedAt = TimeSource.Monotonic.markNow())
    }

    // A stopped run may still be unwinding, and its late updates must not touch the next one.
    private fun updateRun(id: Int, change: (RunState) -> RunState) =
        _state.update { if (it.id == id && it.running) change(it) else it }

    private inner class Host(private val id: Int) : AgentHost {
        override val corrections = MutableStateFlow(emptyList<String>())

        override fun onStatus(status: AgentStatus) = updateRun(id) { it.copy(status = status) }

        override fun onUsage(usage: TokenUsage) = updateRun(id) { it.copy(usage = it.usage + usage) }

        override fun onStep(entry: String) {
            DebugLog.screen { entry }
            updateRun(id) { it.copy(steps = it.steps + entry) }
        }

        override fun onSay(text: String) {
            _sayings.tryEmit(text)
        }

        override suspend fun awaitResumed(): Boolean {
            val waits = _state.value.paused
            _state.first { !it.paused }
            return waits
        }

        override suspend fun ask(question: String): String =
            replyTo(UserPrompt.Question(question), CompletableDeferred<String>().also { answer = it })

        override suspend fun confirm(confirmation: Confirmation): Decision =
            replyTo(UserPrompt.Confirm(confirmation), CompletableDeferred<Decision>().also { decision = it })

        private suspend fun <T> replyTo(prompt: UserPrompt, reply: CompletableDeferred<T>): T {
            updateRun(id) { it.copy(prompt = prompt) }
            return try {
                reply.await()
            } finally {
                updateRun(id) { it.copy(prompt = null) }
            }
        }
    }

    private companion object {
        val MEMORY = 10.minutes
        const val MAX_EARLIER = 3
    }
}
