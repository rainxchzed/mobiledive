package dev.rainxchzed.mobiledive.voice

import dev.rainxchzed.mobiledive.agent.AgentOutcome
import dev.rainxchzed.mobiledive.agent.AgentRunner
import dev.rainxchzed.mobiledive.agent.RunState
import dev.rainxchzed.mobiledive.agent.UserPrompt
import dev.rainxchzed.mobiledive.safety.Decision
import dev.rainxchzed.mobiledive.safety.Said
import dev.rainxchzed.mobiledive.safety.Way
import dev.rainxchzed.mobiledive.safety.YesNo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// One conversation with an open mic, from start until the owner ends it or goes quiet. Runs on one thread, the main one.
class Conversation(
    private val scope: CoroutineScope,
    private val runner: AgentRunner,
    private val voice: SpeechOutput,
    private val talk: TalkSession,
    private val cue: HoldCue,
    private val phone: OwnerPhone,
) {
    private data class Own(
        val open: Boolean = false,
        val hearing: String? = null,
        val holding: Boolean = false,
        val typing: Boolean = false,
        val secondsLeft: Int? = null,
        // The last prompt that was read out in full or cut short by the owner. Only that one can get a yes.
        val asked: Pair<Int, Int>? = null,
        // An answer that is being understood right now.
        val judging: String? = null,
        val problem: VoiceProblem? = null,
        val nothingHeard: Boolean = false,
        val closedRun: Int = 0,
    )

    private val own = MutableStateFlow(Own())
    private var holdJob: Job? = null
    private var release = CompletableDeferred<Unit>()
    private var countdown: ((Talk) -> Unit)? = null
    private var lastSign = 0L
    private var lastVoice = 0L
    private var turnStartedAt = 0L
    private var goalAt = 0L
    private var silenced = false

    private val _state = MutableStateFlow(ConversationState())
    val state = _state.asStateFlow()

    fun start(goal: String? = null) {
        if (!phone.isAwake()) return
        if (!own.value.open) open()
        if (!goal.isNullOrBlank()) begin(Said(goal))
    }

    // Ends everything at once, for example when the screen turns off.
    fun end() {
        voice.stop()
        cue.letGo()
        runner.stop()
        scope.coroutineContext.cancelChildren()
        countdown = null
        own.value = Own()
        _state.value = ConversationState()
        phone.onConversationEnd()
    }

    // Any touch silences the voice before anything else happens.
    fun onTouch() {
        silenced = voice.speaking.value
        if (silenced) voice.stop()
        onSign()
    }

    // A tap that didn't silence anything puts the result away, or tries the mic again.
    fun onTap() {
        if (!silenced) own.update { it.copy(problem = null, closedRun = finishedRun(it)) }
    }

    fun onHold() {
        voice.stop()
        holdJob?.cancel()
        own.update { it.copy(holding = true, typing = false, problem = null, nothingHeard = false, closedRun = finishedRun(it)) }
        hear(Talk.Hearing(""))
        cue.hold()
        val released = CompletableDeferred<Unit>()
        release = released
        holdJob = scope.launch {
            val hearing = talk.listen(phone.language(), released) { hear(Talk.Hearing(it)) }
            own.update { it.copy(holding = false, problem = (hearing as? Hearing.Failed)?.problem) }
            hear(if (hearing is Hearing.Heard) Talk.Said(hearing.text, hearing.sure) else Talk.Silence)
            if (hearing != Hearing.Nothing) return@launch
            own.update { it.copy(nothingHeard = true) }
            delay(NOTICE_MILLIS)
            own.update { it.copy(nothingHeard = false) }
        }
    }

    // The sound and the vibration come first, before the last words are even recognized.
    fun onRelease() {
        if (!own.value.holding) return
        cue.play()
        release.complete(Unit)
    }

    fun onStopClick() {
        voice.stop()
        runner.stop()
    }

    fun onTypeClick() = own.update { it.copy(typing = true) }

    fun onAnswer(text: String) {
        own.update { it.copy(typing = false) }
        runner.answer(Said(text))
    }

    fun onDecision(allowed: Boolean) = runner.decide(if (allowed) Decision.ALLOWED else Decision.DENIED)

    // Typing an answer also shows that the owner is still there.
    fun onSign() {
        lastSign = phone.now()
    }

    fun hear(talk: Talk) {
        if (talk == Talk.Started) {
            lastVoice = phone.now()
            countdown?.invoke(talk)
            return
        }
        if (talk != Talk.Silence) onSign()
        if (own.value.hearing == null) turnStartedAt = phone.now()
        own.update { it.copy(hearing = (talk as? Talk.Hearing)?.text) }
        countdown?.invoke(talk) ?: onTalk(talk)
    }

    private fun open() {
        phone.onConversationStart()
        voice.prepare()
        cue.prepare()
        runner.openConversation()
        onSign()
        own.value = Own(open = true, closedRun = runner.state.value.id)
        scope.launch { combine(runner.state, own, voice.speaking, ::toState).collect { _state.value = it } }
        scope.launch { runner.sayings.collect { if (own.value.hearing == null) voice.say(it) } }
        scope.launch { keepListening() }
        scope.launch { endWhenQuiet() }
        scope.launch {
            runner.state.distinctUntilChangedBy { listOf(it.id, it.prompts, it.prompt, it.outcome) }.collectLatest(::announce)
        }
    }

    // The mic is closed while the app speaks, so it never hears itself.
    private suspend fun keepListening() {
        combine(own, voice.speaking) { own, speaking -> !speaking && !own.holding && own.problem == null }
            .distinctUntilChanged()
            .collectLatest { mayListen ->
                if (!mayListen) return@collectLatest
                val problem = talk.converse(phone.language(), ::hear)
                own.update { it.copy(problem = problem) }
            }
    }

    // Work and speech don't count as silence. Only waiting for the owner does.
    private suspend fun endWhenQuiet() {
        combine(runner.state, own, voice.speaking) { run, own, speaking -> !speaking && own.hearing == null && waitsForOwner(run, own) }
            .distinctUntilChanged()
            .collectLatest { waiting ->
                if (!waiting) return@collectLatest
                // Someone who is typing a password or paying doesn't talk, so touches count too.
                val handsOn = (runner.state.value.prompt as? UserPrompt.Question)?.handsOn == true
                awaitQuiet(QUIET_MILLIS, if (handsOn) HANDS_ON_MILLIS else FOREVER_MILLIS, phone::now) {
                    if (handsOn) maxOf(lastSign, phone.lastTouchAt()) else lastSign
                }
                end()
            }
    }

    // Yes or no questions run out by themselves, unless the phone can't listen.
    private fun waitsForOwner(run: RunState, own: Own): Boolean =
        !run.running || run.prompt is UserPrompt.Question || (run.prompt != null && own.problem != null)

    private fun onTalk(talk: Talk) {
        when (talk) {
            is Talk.Hearing -> if (runner.state.value.prompt == null) {
                runner.pause()
                if (talk.paused && !SpokenCommand.isBye(talk.text) && !SpokenCommand.isStop(talk.text)) runner.prepare(talk.text)
            }
            Talk.Silence -> runner.resume()
            Talk.Started -> Unit
            is Talk.Said -> onSaid(Said(talk.text, talk.sure))
        }
    }

    private fun onSaid(said: Said) {
        val run = runner.state.value
        val stop = SpokenCommand.isStop(said.text)
        when {
            SpokenCommand.isBye(said.text) -> end()
            run.prompt != null && run.prompt !is UserPrompt.Question -> onSpokenDecision(said, stop, run)
            stop -> runner.stop()
            run.prompt != null -> runner.answer(said)
            run.running -> if (goesOn(said.text)) goOn(said) else runner.correct(said)
            else -> begin(said)
        }
    }

    private fun begin(goal: Said) {
        goalAt = phone.now()
        runner.start(goal)
    }

    private fun goOn(more: Said) {
        goalAt = phone.now()
        runner.extend(more)
    }

    // A long pause can split a request in two. A no or a stop makes it a correction instead.
    private fun goesOn(text: String) = turnStartedAt - goalAt <= GOES_ON_MILLIS && !SpokenCommand.objects(text)

    // A yes counts only for a question the owner already knew when they said it, and only when it was heard clearly.
    private fun onSpokenDecision(said: Said, stop: Boolean, run: RunState) {
        val mayAllow = said.sure && own.value.asked == run.id to run.prompts
        val plain = if (stop) Decision.DENIED else YesNo.decide(said.text)
        when {
            plain == Decision.DENIED -> runner.decide(plain)
            plain == Decision.ALLOWED && mayAllow && own.value.judging == null -> runner.decide(plain)
            else -> {
                own.update { it.copy(judging = said.text) }
                runner.decide(said, mayAllow)
            }
        }
    }

    private suspend fun announce(run: RunState) {
        own.update { it.copy(typing = false, secondsLeft = null, judging = null) }
        val prompt = run.prompt
        if (prompt != null) return ask(run, prompt)
        if (run.outcome == null || run.id == own.value.closedRun) return
        if (run.outcome == AgentOutcome.Goodbye) return end()
        if (run.outcome != AgentOutcome.Stopped) speakToOwner(phone.textOf(run.outcome))
        delay(if (run.outcome == AgentOutcome.Stopped) STOPPED_MILLIS else RESULT_MILLIS)
        own.update { it.copy(closedRun = run.id) }
    }

    private suspend fun ask(run: RunState, prompt: UserPrompt) {
        val countsDown = prompt is UserPrompt.Confirm && prompt.confirmation.way == Way.COUNTDOWN && own.value.problem == null
        // Cancel is there from the first word.
        if (countsDown) own.update { it.copy(secondsLeft = COUNTDOWN_SECONDS) }
        val spoken = speakToOwner(
            when (prompt) {
                is UserPrompt.Question -> prompt.text
                is UserPrompt.Confirm -> prompt.confirmation.question
                is UserPrompt.KeepGoing -> phone.textOf(prompt.limit)
            },
        )
        own.update { it.copy(asked = run.id to run.prompts) }
        if (countsDown && spoken) return countDownAloud()
        own.update { it.copy(secondsLeft = null) }
        // Without a working mic the buttons decide.
        if (prompt is UserPrompt.Question || own.value.problem != null) return
        awaitQuiet(CONFIRM_MILLIS, LONGEST_CONFIRM_MILLIS, phone::now) {
            if (own.value.hearing != null) phone.now() else maxOf(lastSign, lastVoice)
        }
        if (own.value.problem == null) runner.decide(Decision.UNCLEAR)
    }

    private suspend fun countDownAloud() {
        val end = countDown(COUNTDOWN_SECONDS, ::onTick) { onTalk ->
            countdown = onTalk
            try {
                own.first { it.problem != null }
            } finally {
                countdown = null
            }
        }
        when (end) {
            CountdownEnd.Finished -> runner.decide(if (phone.isAwake()) Decision.ALLOWED else Decision.DENIED)
            CountdownEnd.Cancelled -> runner.decide(Decision.DENIED)
            is CountdownEnd.Interrupted -> onInterrupted(Said(end.said.text, end.said.sure))
        }
    }

    // Android can take seconds to report that the screen went off.
    private fun onTick(secondsLeft: Int) {
        if (phone.isAwake()) own.update { it.copy(secondsLeft = secondsLeft) } else end()
    }

    private fun onInterrupted(said: Said) {
        if (SpokenCommand.isBye(said.text)) return end()
        runner.correct(said)
        runner.decide(Decision.UNCLEAR)
    }

    private suspend fun speakToOwner(text: String): Boolean {
        own.first { it.hearing == null }
        return voice.speak(text)
    }

    // A new turn also puts away the result of the last task.
    private fun finishedRun(own: Own): Int = runner.state.value.let { if (it.running) own.closedRun else it.id }

    private fun toState(run: RunState, own: Own, speaking: Boolean): ConversationState {
        val prompt = run.prompt
        val card = when {
            prompt is UserPrompt.Confirm && own.secondsLeft != null -> Card.CountingDown(prompt.confirmation, own.secondsLeft)
            prompt is UserPrompt.Confirm -> Card.Confirming(prompt.confirmation)
            prompt is UserPrompt.Question -> Card.Asking(prompt.text, own.typing, prompt.handsOn)
            prompt is UserPrompt.KeepGoing -> Card.KeepGoing(prompt.limit)
            own.problem != null -> Card.Problem(own.problem)
            own.nothingHeard -> Card.NothingHeard
            run.running -> Card.Working(run.status)
            run.outcome != null && run.id != own.closedRun -> Card.Result(run.outcome)
            else -> null
        }
        val mic = when {
            speaking -> MicLook.SPEAKING
            own.problem != null -> MicLook.OFF
            run.running && prompt == null && own.hearing == null -> MicLook.WORKING
            else -> MicLook.LISTENING
        }
        val steps = if (run.id == own.closedRun) 0 else run.steps.size
        return ConversationState(own.open, mic, own.hearing ?: own.judging, card, run.running, steps, run.spent)
    }

    private companion object {
        const val QUIET_MILLIS = 60_000L
        const val HANDS_ON_MILLIS = 600_000L
        const val FOREVER_MILLIS = 86_400_000L
        const val CONFIRM_MILLIS = 8_000L
        const val GOES_ON_MILLIS = 4_000L
        const val LONGEST_CONFIRM_MILLIS = 30_000L
        const val COUNTDOWN_SECONDS = 5
        const val NOTICE_MILLIS = 3_500L
        const val RESULT_MILLIS = 5_000L
        const val STOPPED_MILLIS = 1_500L
    }
}
