package dev.rainxchzed.mobiledive.agent

import dev.rainxchzed.mobiledive.data.DebugLog
import dev.rainxchzed.mobiledive.llm.LlmClient
import dev.rainxchzed.mobiledive.llm.LlmError
import dev.rainxchzed.mobiledive.llm.LlmRequest
import dev.rainxchzed.mobiledive.llm.LlmResult
import dev.rainxchzed.mobiledive.llm.TokenUsage
import dev.rainxchzed.mobiledive.safety.Confirmation
import dev.rainxchzed.mobiledive.safety.Decision
import dev.rainxchzed.mobiledive.safety.OwnerWords
import dev.rainxchzed.mobiledive.safety.SafetyGuard
import dev.rainxchzed.mobiledive.safety.Said
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlin.time.measureTimedValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface UserPrompt {
    data class Question(val text: String, val handsOn: Boolean = false) : UserPrompt
    data class Confirm(val confirmation: Confirmation) : UserPrompt
    data class KeepGoing(val limit: Limit) : UserPrompt
}

// Tokens used in this conversation, and how many it may use before it has to ask.
data class Spent(val tokens: Long = 0, val budget: Long = 0)

data class RunState(
    val id: Int = 0,
    val goal: String = "",
    val running: Boolean = false,
    val paused: Boolean = false,
    val status: AgentStatus = AgentStatus.Idle,
    val steps: List<String> = emptyList(),
    // True as soon as an action or a question began. Its step is written down only when it is over.
    val touched: Boolean = false,
    val usage: TokenUsage = TokenUsage(),
    val spent: Spent = Spent(),
    val prompt: UserPrompt? = null,
    // Counts the prompts of this task, because the same one can come twice in a row.
    val prompts: Int = 0,
    val outcome: AgentOutcome? = null,
    val endedAt: TimeMark? = null,
)

class AgentRunner(
    private val scope: CoroutineScope,
    private val phone: Phone,
    private val setups: TaskSetups,
) {
    private val _state = MutableStateFlow(RunState())
    val state = _state.asStateFlow()

    // Short lines to speak while the task goes on.
    private val _sayings = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val sayings = _sayings.asSharedFlow()

    private var job: Job? = null
    private var answer: CompletableDeferred<String>? = null
    private var replies: Channel<Reply>? = null
    private var corrections = MutableStateFlow(emptyList<String>())

    // What the owner said themselves for this task, and for the one before it in the same conversation.
    private var said = MutableStateFlow(emptyList<Said>())
    private var saidBefore = emptyList<Said>()

    // How many times the owner let this conversation go past its token budget.
    private var extensions = 0

    // Lets the owner say "the first one" about what the last task found.
    private var earlier = emptyList<RunState>()

    private var early: EarlyAnswer? = null

    // A new conversation starts counting tokens from zero, and nothing said earlier counts as asked for.
    @Synchronized
    fun openConversation() {
        if (_state.value.running) return
        extensions = 0
        said = MutableStateFlow(emptyList())
        _state.update { it.copy(spent = Spent()) }
    }

    // The owner paused, and may be done. The model is asked already, but nothing is done on the phone.
    @Synchronized
    fun prepare(goal: String) {
        if (goal.isBlank() || _state.value.running) return
        val past = remembered().map(::past)
        early?.cancel()
        early = EarlyAnswer(scope, phone) {
            // Close to the budget, the task has to ask the owner first.
            val setup = setups.read()?.takeIf { _state.value.spent.tokens < it.tokenBudget * (1L + extensions) * EARLY_SHARE }
            setup?.let { EarlyAnswer.Question(counted(it.client), SafetyGuard(it.rules, it.facts), goal, past) }
        }
    }

    @Synchronized
    fun start(goal: Said) {
        if (goal.text.isBlank() || _state.value.running) return
        begin(goal, before = said.value)
    }

    // The owner went on talking before anything was done, so both parts are one goal.
    @Synchronized
    fun extend(more: Said) {
        val run = _state.value
        val untouched = run.running && run.prompt == null && run.steps.isEmpty() && !run.touched
        if (!untouched) return correct(more)
        job?.cancel()
        begin(Said("${run.goal} ${more.text.trim()}", said.value.all { it.sure } && more.sure), saidBefore)
    }

    private fun begin(goal: Said, before: List<Said>) {
        val id = _state.value.id + 1
        earlier = remembered()
        val host = Host(id)
        val early = early.also { early = null }
        corrections = host.corrections
        saidBefore = before
        said = MutableStateFlow(listOf(goal))
        _state.update {
            RunState(id = id, goal = goal.text.trim(), running = true, status = AgentStatus.ReadingScreen, spent = it.spent)
        }
        job = scope.launch {
            val outcome = try {
                execute(goal.text, host, early)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DebugLog.write(failure.stackTraceToString())
                AgentOutcome.Crashed
            }
            finish(id, outcome)
        }.also { it.invokeOnCompletion { early?.cancel() } }
    }

    @Synchronized
    fun stop() {
        early?.cancel()
        early = null
        if (!_state.value.running) return
        job?.cancel()
        finish(_state.value.id, AgentOutcome.Stopped)
    }

    fun answer(answer: Said) {
        said.update { it + answer }
        this.answer?.complete(answer.text)
    }

    fun decide(decision: Decision) {
        replies?.trySend(Reply.Plain(decision))
    }

    // Longer answers go to the judge. A yes that was hard to hear, or came before the question, never counts.
    fun decide(answer: Said, mayAllow: Boolean) {
        replies?.trySend(Reply.Words(answer, mayAllow))
    }

    // The current action still finishes. Nothing new starts until resume or correct.
    fun pause() = setPaused(true)

    fun resume() = setPaused(false)

    fun correct(correction: Said) {
        said.update { it + correction }
        corrections.update { it + correction.text }
        resume()
    }

    private fun setPaused(paused: Boolean) = _state.update { if (it.running) it.copy(paused = paused) else it }

    private suspend fun execute(goal: String, host: Host, early: EarlyAnswer?): AgentOutcome {
        val setup = setups.read() ?: return AgentOutcome.Failed(LlmError.NotConfigured)
        val client = counted(setup.client)
        host.prepare(client, setup.tokenBudget)
        val (now, before) = said to saidBefore
        val guard = SafetyGuard(setup.rules, setup.facts) { OwnerWords(now.value, before) }
        return AgentLoop(phone, early?.before(client) ?: client, host, guard, setup.maxSteps, earlier.map(::past)).run(goal)
    }

    private fun remembered() =
        (earlier + _state.value).filter { run -> run.endedAt?.let { it.elapsedNow() < MEMORY } == true }.takeLast(MAX_EARLIER)

    private fun past(run: RunState) = PastTask(
        run.goal,
        when (val outcome = run.outcome) {
            is AgentOutcome.Finished -> outcome.summary
            AgentOutcome.Stopped -> "the owner stopped it"
            AgentOutcome.Goodbye -> "the owner said goodbye"
            else -> "it wasn't finished"
        },
    )

    // An early answer that nobody needs was paid for too, so tokens are counted here and not where they are used.
    private fun counted(client: LlmClient) = object : LlmClient {
        override suspend fun next(request: LlmRequest): LlmResult {
            val (result, time) = measureTimedValue { client.next(request) }
            DebugLog.write("Timing, model: ${time.inWholeMilliseconds} ms, ${result.usage.output} tokens out")
            _state.update { it.copy(spent = it.spent.copy(tokens = it.spent.tokens + result.usage.total)) }
            return result
        }
    }

    private fun finish(id: Int, outcome: AgentOutcome) = updateRun(id) {
        it.copy(running = false, paused = false, status = AgentStatus.Idle, prompt = null, outcome = outcome, endedAt = TimeSource.Monotonic.markNow())
    }

    // A stopped run may still be unwinding, and its late updates must not touch the next one.
    private fun updateRun(id: Int, change: (RunState) -> RunState) =
        _state.update { if (it.id == id && it.running) change(it) else it }

    private sealed interface Reply {
        data class Plain(val decision: Decision) : Reply
        data class Words(val said: Said, val mayAllow: Boolean) : Reply
        data class Judged(val decision: Decision, val answers: Int) : Reply
    }

    private inner class Host(private val id: Int) : AgentHost {
        override val corrections = MutableStateFlow(emptyList<String>())
        private var tokenBudget = 0
        private lateinit var judge: AnswerJudge

        fun prepare(client: LlmClient, tokens: Int) {
            judge = AnswerJudge(client, ::onUsage)
            setBudget(tokens)
        }

        private fun setBudget(tokens: Int) {
            tokenBudget = tokens
            updateRun(id) { it.copy(spent = it.spent.copy(budget = tokens * (1L + extensions))) }
        }

        override fun onStatus(status: AgentStatus) = updateRun(id) {
            it.copy(status = status, touched = it.touched || status != AgentStatus.Thinking && status != AgentStatus.ReadingScreen)
        }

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

        override suspend fun ask(question: String, handsOn: Boolean): String {
            val reply = CompletableDeferred<String>().also { answer = it }
            return showing(UserPrompt.Question(question, handsOn)) { reply.await() }
        }

        // The judge gets the app's own description, because the model wrote the question that was spoken.
        override suspend fun confirm(confirmation: Confirmation): Answer =
            decideOn(UserPrompt.Confirm(confirmation), "${confirmation.fact}?")

        override fun outOfTokens(): Boolean = _state.value.spent.let { it.tokens >= it.budget }

        override suspend fun keepGoing(limit: Limit): Boolean {
            val question = "The task reached its limit of ${if (limit is Limit.Steps) "steps" else "tokens"}. Go on with it?"
            if (decideOn(UserPrompt.KeepGoing(limit), question).decision != Decision.ALLOWED) return false
            if (limit == Limit.Tokens) {
                extensions++
                setBudget(tokenBudget)
            }
            return true
        }

        // Whatever the owner adds while the judge is thinking counts too, so an older verdict is dropped.
        private suspend fun decideOn(prompt: UserPrompt, question: String): Answer {
            val incoming = Channel<Reply>(Channel.UNLIMITED).also { replies = it }
            val heard = mutableListOf<Said>()
            fun words() = heard.joinToString(" ") { it.text }
            val decision = showing(prompt) {
                coroutineScope {
                    var judging: Job? = null
                    var decision: Decision? = null
                    while (decision == null) {
                        when (val reply = incoming.receive()) {
                            is Reply.Plain -> decision = reply.decision
                            is Reply.Judged -> if (reply.answers == heard.size) decision = reply.decision
                            is Reply.Words -> {
                                heard += reply.said
                                judging?.cancel()
                                val (words, answers) = words() to heard.size
                                if (reply.mayAllow) {
                                    judging = launch { incoming.send(Reply.Judged(judge.decide(question, words), answers)) }
                                } else {
                                    decision = Decision.UNCLEAR
                                }
                            }
                        }
                    }
                    judging?.cancel()
                    decision
                }
            }
            if (decision != Decision.ALLOWED) said.update { it + heard }
            return Answer(decision, words().ifEmpty { null })
        }

        private suspend fun <T> showing(prompt: UserPrompt, reply: suspend () -> T): T {
            updateRun(id) { it.copy(prompt = prompt, prompts = it.prompts + 1) }
            return try {
                reply()
            } finally {
                updateRun(id) { it.copy(prompt = null) }
            }
        }
    }

    private companion object {
        val MEMORY = 10.minutes
        const val MAX_EARLIER = 3
        const val EARLY_SHARE = 0.9
    }
}
