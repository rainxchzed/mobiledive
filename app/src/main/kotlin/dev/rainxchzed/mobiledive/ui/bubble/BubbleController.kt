package dev.rainxchzed.mobiledive.ui.bubble

import android.content.Context
import android.content.Intent
import dev.rainxchzed.mobiledive.MainActivity
import dev.rainxchzed.mobiledive.agent.AgentOutcome
import dev.rainxchzed.mobiledive.agent.AgentRunner
import dev.rainxchzed.mobiledive.agent.AgentStatus
import dev.rainxchzed.mobiledive.agent.RunState
import dev.rainxchzed.mobiledive.agent.UserPrompt
import dev.rainxchzed.mobiledive.data.SettingsRepository
import dev.rainxchzed.mobiledive.safety.Confirmation
import dev.rainxchzed.mobiledive.safety.Decision
import dev.rainxchzed.mobiledive.safety.YesNo
import dev.rainxchzed.mobiledive.ui.common.text
import dev.rainxchzed.mobiledive.voice.Hearing
import dev.rainxchzed.mobiledive.voice.ReleaseCue
import dev.rainxchzed.mobiledive.voice.Speaker
import dev.rainxchzed.mobiledive.voice.TalkSession
import dev.rainxchzed.mobiledive.voice.VoiceProblem
import dev.rainxchzed.mobiledive.voice.VoiceTimer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MicLook { IDLE, LISTENING, WORKING, SPEAKING }

sealed interface BubbleNotice {
    data object HoldToTalk : BubbleNotice
    data object NothingHeard : BubbleNotice
    data class Problem(val problem: VoiceProblem) : BubbleNotice
}

sealed interface BubbleCard {
    data class Listening(val text: String, val released: Boolean, val question: String?) : BubbleCard
    data class Working(val status: AgentStatus) : BubbleCard
    data class Asking(val question: String, val typing: Boolean) : BubbleCard
    data class Confirming(val confirmation: Confirmation, val listening: Boolean) : BubbleCard
    data class Result(val outcome: AgentOutcome) : BubbleCard
    data class Notice(val notice: BubbleNotice) : BubbleCard
}

data class BubbleState(
    val mic: MicLook = MicLook.IDLE,
    val card: BubbleCard? = null,
    val running: Boolean = false,
) {
    val typing: Boolean get() = (card as? BubbleCard.Asking)?.typing == true

    // The screen may sleep while the owner is being asked something, but not in the middle of the work.
    val keepsScreenOn: Boolean get() = running && card !is BubbleCard.Asking && card !is BubbleCard.Confirming
}

// Everything here runs on the main thread.
class BubbleController(
    private val context: Context,
    private val runner: AgentRunner,
    private val speaker: Speaker,
    private val talk: TalkSession,
    private val cue: ReleaseCue,
    private val timer: VoiceTimer,
    private val settings: SettingsRepository,
) {
    private data class Turn(val text: String = "", val released: Boolean = false)

    private data class Own(
        val turn: Turn? = null,
        val notice: BubbleNotice? = null,
        val typing: Boolean = false,
        val awaitingYes: Boolean = false,
        val closedRun: Int = 0,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val own = MutableStateFlow(Own())
    private var turnJob: Job? = null
    private var noticeJob: Job? = null
    private var yesNoJob: Job? = null
    private var promptAtHold: UserPrompt? = null
    private var release = CompletableDeferred<Unit>()

    val state = MutableStateFlow(BubbleState())

    fun start() {
        speaker.prepare()
        cue.prepare()
        scope.coroutineContext.cancelChildren()
        own.value = Own(closedRun = runner.state.value.id)
        scope.launch { combine(runner.state, own, speaker.speaking, ::toState).collect { state.value = it } }
        scope.launch { runner.sayings.collect(speaker::say) }
        scope.launch {
            runner.state.map { Triple(it.id, it.prompt, it.outcome) }.distinctUntilChanged()
                .collectLatest { (id, prompt, outcome) -> announce(id, prompt, outcome) }
        }
    }

    // Ends everything at once, for example when the screen turns off.
    fun shutDown() {
        speaker.stop()
        cue.letGo()
        runner.stop()
        scope.coroutineContext.cancelChildren()
        own.value = Own()
        state.value = BubbleState()
    }

    // Any touch silences the voice first, and returns true if there was something to silence.
    fun onTouch(): Boolean {
        val wasSpeaking = speaker.speaking.value
        if (wasSpeaking) speaker.stop()
        return wasSpeaking
    }

    fun onMicTap() {
        if (state.value.card == null) show(BubbleNotice.HoldToTalk)
    }

    fun onMicHold() {
        speaker.stop()
        turnJob?.cancel()
        noticeJob?.cancel()
        yesNoJob?.cancel()
        promptAtHold = runner.state.value.prompt
        if (promptAtHold == null) runner.pause()
        cue.hold()
        val released = CompletableDeferred<Unit>()
        release = released
        own.update { it.copy(turn = Turn(), notice = null, typing = false, closedRun = finishedRun(it)) }
        turnJob = scope.launch {
            val language = settings.voice.first().locale().toLanguageTag()
            val hearing = talk.listen(language, released) { text ->
                own.update { it.copy(turn = it.turn?.copy(text = text)) }
            }
            own.update { it.copy(turn = null) }
            onHeard(hearing)
        }
    }

    // The sound and the vibration come first, before the last words are even recognized.
    fun onMicRelease() {
        timer.released()
        cue.play()
        release.complete(Unit)
        own.update { it.copy(turn = it.turn?.copy(released = true)) }
    }

    // The finger moved the bubble instead of talking.
    fun onMicHoldCancelled() {
        cue.letGo()
        turnJob?.cancel()
        own.update { it.copy(turn = null) }
        runner.resume()
    }

    fun onStopClick() {
        speaker.stop()
        runner.stop()
        turnJob?.cancel()
        own.update { it.copy(turn = null, typing = false) }
    }

    fun onTypeClick() = own.update { it.copy(typing = true) }

    fun onAnswer(text: String) {
        own.update { it.copy(typing = false) }
        runner.answer(text)
    }

    fun onDecision(allowed: Boolean) = runner.decide(if (allowed) Decision.ALLOWED else Decision.DENIED)

    fun onCloseClick() = own.update { it.copy(closedRun = finishedRun(it)) }

    private fun onHeard(hearing: Hearing) {
        val run = runner.state.value
        when (hearing) {
            is Hearing.Heard -> when {
                run.prompt is UserPrompt.Question -> runner.answer(hearing.text)
                run.prompt is UserPrompt.Confirm -> onSpokenDecision(hearing.text, run.prompt)
                run.running -> runner.correct(hearing.text)
                else -> runner.start(hearing.text)
            }
            Hearing.Nothing -> {
                if (run.prompt is UserPrompt.Confirm) runner.decide(Decision.UNCLEAR)
                runner.resume()
                show(BubbleNotice.NothingHeard)
            }
            is Hearing.Failed -> {
                runner.resume()
                show(BubbleNotice.Problem(hearing.problem))
                if (hearing.problem == VoiceProblem.NO_PERMISSION) openApp()
            }
        }
    }

    // A yes counts only when the question was already there when the owner began to talk.
    private fun onSpokenDecision(text: String, prompt: UserPrompt) {
        val decision = if (prompt == promptAtHold) YesNo.decide(text) else Decision.UNCLEAR
        if (decision == Decision.UNCLEAR) runner.correct(text)
        runner.decide(decision)
    }

    // When the phone can't listen, the question stays and the buttons decide.
    private suspend fun confirmByVoice(question: String) = coroutineScope {
        speaker.speak(question)
        if (own.value.turn != null) return@coroutineScope
        yesNoJob = launch {
            own.update { it.copy(awaitingYes = true) }
            try {
                when (val hearing = talk.listenFor(settings.voice.first().locale().toLanguageTag(), CONFIRM_MILLIS)) {
                    is Hearing.Heard -> runner.decide(YesNo.decide(hearing.text))
                    Hearing.Nothing -> runner.decide(Decision.UNCLEAR)
                    is Hearing.Failed -> Unit
                }
            } finally {
                own.update { it.copy(awaitingYes = false) }
            }
        }
    }

    private suspend fun announce(id: Int, prompt: UserPrompt?, outcome: AgentOutcome?) {
        if (prompt != null) own.first { it.turn == null }
        when (prompt) {
            is UserPrompt.Question -> speaker.speak(prompt.text)
            is UserPrompt.Confirm -> confirmByVoice(prompt.confirmation.question)
            null -> Unit
        }
        if (outcome == null || id == own.value.closedRun) return
        if (outcome != AgentOutcome.Stopped) speaker.speak(outcome.text(context.resources))
        delay(if (outcome == AgentOutcome.Stopped) STOPPED_MILLIS else RESULT_MILLIS)
        own.update { it.copy(closedRun = id) }
    }

    private fun show(notice: BubbleNotice) {
        noticeJob?.cancel()
        own.update { it.copy(notice = notice) }
        noticeJob = scope.launch {
            delay(NOTICE_MILLIS)
            own.update { it.copy(notice = null) }
        }
    }

    // A new turn also puts away the result of the last task.
    private fun finishedRun(own: Own): Int = runner.state.value.let { if (it.running) own.closedRun else it.id }

    private fun openApp() {
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun toState(run: RunState, own: Own, speaking: Boolean): BubbleState {
        val question = when (run.prompt) {
            is UserPrompt.Question -> run.prompt.text
            is UserPrompt.Confirm -> run.prompt.confirmation.question
            null -> null
        }
        val card = when {
            own.turn != null -> BubbleCard.Listening(own.turn.text, own.turn.released, question)
            run.prompt is UserPrompt.Confirm -> BubbleCard.Confirming(run.prompt.confirmation, own.awaitingYes)
            run.prompt is UserPrompt.Question -> BubbleCard.Asking(run.prompt.text, own.typing)
            own.notice != null -> BubbleCard.Notice(own.notice)
            run.running -> BubbleCard.Working(run.status)
            run.outcome != null && run.id != own.closedRun -> BubbleCard.Result(run.outcome)
            else -> null
        }
        val mic = when {
            own.turn?.released == false || own.awaitingYes -> MicLook.LISTENING
            speaking -> MicLook.SPEAKING
            run.running || own.turn != null -> MicLook.WORKING
            else -> MicLook.IDLE
        }
        return BubbleState(mic, card, run.running)
    }

    private companion object {
        const val NOTICE_MILLIS = 3_500L
        const val RESULT_MILLIS = 5_000L
        const val STOPPED_MILLIS = 1_500L
        const val CONFIRM_MILLIS = 8_000L
    }
}
