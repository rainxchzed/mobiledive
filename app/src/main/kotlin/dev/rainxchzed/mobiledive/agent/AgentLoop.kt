package dev.rainxchzed.mobiledive.agent

import dev.rainxchzed.mobiledive.accessibility.ScreenSnapshot
import dev.rainxchzed.mobiledive.llm.LlmClient
import dev.rainxchzed.mobiledive.llm.LlmResult
import dev.rainxchzed.mobiledive.llm.TokenUsage
import dev.rainxchzed.mobiledive.safety.Confirmation
import dev.rainxchzed.mobiledive.safety.Decision
import dev.rainxchzed.mobiledive.safety.SafetyGuard
import dev.rainxchzed.mobiledive.safety.Verdict
import dev.rainxchzed.mobiledive.safety.Way
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.selects.select

interface AgentHost {
    // What the owner said during the task, oldest first.
    val corrections: StateFlow<List<String>>

    fun onStatus(status: AgentStatus)

    fun onUsage(usage: TokenUsage)

    fun onStep(entry: String)

    fun onSay(text: String)

    // Waits while the owner is talking, and returns true if it had to wait.
    suspend fun awaitResumed(): Boolean

    // Hands on means the owner has to do something on the phone before they can answer.
    suspend fun ask(question: String, handsOn: Boolean): String

    suspend fun confirm(confirmation: Confirmation): Decision

    // True when the token budget of the conversation is used up.
    fun outOfTokens(): Boolean

    // Asks whether to go on past a limit.
    suspend fun keepGoing(limit: Limit): Boolean
}

sealed interface Limit {
    data class Steps(val count: Int) : Limit
    data object Tokens : Limit
}

class AgentLoop(
    private val phone: Phone,
    private val llm: LlmClient,
    private val host: AgentHost,
    private val guard: SafetyGuard,
    private val maxSteps: Int,
    private val earlier: List<PastTask> = emptyList(),
) {
    private val history = mutableListOf<String>()
    private val corrections = mutableListOf<String>()
    private var tapWithoutEffect: String? = null

    // True after an action that only the owner may do, so the next question is about them doing it.
    private var ownersPart = false

    // What got no yes, with the screen it was on. Asking the same thing again would only wear the owner down.
    private val turnedDown = mutableSetOf<Pair<String, String>>()

    suspend fun run(goal: String): AgentOutcome {
        host.onStatus(AgentStatus.ReadingScreen)
        var screen = read() ?: return AgentOutcome.ServiceOff
        var misses = 0
        var turns = 0
        var allowed = maxSteps
        while (true) {
            val waited = host.awaitResumed()
            if (takeCorrections() || waited) screen = read() ?: return AgentOutcome.ServiceOff
            if (turns == allowed) {
                if (!host.keepGoing(Limit.Steps(turns))) return AgentOutcome.OutOfSteps(turns)
                allowed += maxSteps
                screen = read() ?: return AgentOutcome.ServiceOff
            }
            if (host.outOfTokens()) {
                if (!host.keepGoing(Limit.Tokens)) return AgentOutcome.OutOfTokens
                screen = read() ?: return AgentOutcome.ServiceOff
            }
            host.onStatus(AgentStatus.Thinking)
            val request = AgentPrompt.request(goal, corrections, history, screen.text, earlier)
            val result = untilCorrected { llm.next(request) } ?: continue
            host.onUsage(result.usage)
            host.awaitResumed()
            // An answer to the old goal is dropped when the owner corrected it meanwhile.
            if (hasNewCorrections()) continue
            turns++
            val reply = when (result) {
                is LlmResult.Failure -> return AgentOutcome.Failed(result.error)
                is LlmResult.Success -> result.reply
            }
            when (val parsed = reply.toolCall?.let(AgentTools::parse)) {
                is AgentTools.Parsed.Valid -> {
                    misses = 0
                    if (parsed.action is AgentAction.Done) return AgentOutcome.Finished(parsed.action.summary)
                    screen = step(parsed, screen) ?: return AgentOutcome.ServiceOff
                }
                is AgentTools.Parsed.Invalid -> {
                    if (++misses == MAX_MISSES) return AgentOutcome.NoAction
                    history += "invalid call, nothing was done: ${parsed.reason}"
                }
                null -> {
                    if (++misses == MAX_MISSES) return AgentOutcome.NoAction
                    history += "you answered without a tool call, so nothing was done. Call exactly one tool"
                }
            }
        }
    }

    private suspend fun step(call: AgentTools.Parsed.Valid, screen: ScreenSnapshot): ScreenSnapshot? {
        val action = call.action
        val what = action.describe(screen)
        val result = when (val clearance = clear(call, screen)) {
            is Clearance.Refused -> clearance.result
            is Clearance.Granted -> {
                host.onStatus(action.status(screen))
                act(action, clearance.screen, preferGesture = action is AgentAction.Tap && what == tapWithoutEffect)
            }
        }
        host.onStatus(AgentStatus.ReadingScreen)
        val next = read() ?: return null
        val changed = next.text != screen.text
        tapWithoutEffect = what.takeIf { action is AgentAction.Tap && !changed }
        val entry = "$what: ${outcome(action, result, changed)}"
        history += entry
        host.onStep(entry)
        return next
    }

    private suspend fun read(): ScreenSnapshot? = phone.readScreen()?.let(guard::visible)

    private sealed interface Clearance {
        class Granted(val screen: ScreenSnapshot) : Clearance
        class Refused(val result: ActionResult.Failed) : Clearance
    }

    // A line to speak is said only when nothing has to be asked first.
    private suspend fun clear(call: AgentTools.Parsed.Valid, screen: ScreenSnapshot): Clearance {
        val app = (call.action as? AgentAction.OpenApp)?.let { phone.findApp(it.name) }
        if (app != null && guard.blocksApp(app.packageName, app.label)) return refused("${app.label} is blocked for you")
        when (val verdict = guard.check(call.action, screen, call.question)) {
            Verdict.Allow -> if (call.action !is AgentAction.AskUser) call.say?.let(host::onSay)
            is Verdict.Refuse -> {
                ownersPart = true
                return refused(verdict.reason)
            }
            is Verdict.Confirm -> {
                host.onStatus(AgentStatus.WaitingForYou)
                return confirm(call, screen, verdict.confirmation)
            }
        }
        if (call.action !is AgentAction.AskUser) ownersPart = false
        return Clearance.Granted(screen)
    }

    private suspend fun confirm(call: AgentTools.Parsed.Valid, screen: ScreenSnapshot, confirmation: Confirmation): Clearance {
        if (confirmation.way == Way.OWNER) {
            val answer = host.ask(confirmation.question, handsOn = true)
            return refused("Only the owner may do this part. They were asked to, and answered \"$answer\". Go on from the latest screen")
        }
        val asked = confirmation.fact to screen.text
        if (asked in turnedDown) return refused("You already asked this and got no yes, so the owner was not asked again")
        val decision = host.confirm(confirmation)
        if (decision != Decision.ALLOWED) turnedDown += asked
        // The owner can use the phone during a countdown, so it must still be the same chat and the same text.
        val latest = if (confirmation.way == Way.COUNTDOWN && decision == Decision.ALLOWED) read() else screen
        val same = latest === screen ||
            latest != null && (guard.check(call.action, latest, call.question) as? Verdict.Confirm)?.confirmation == confirmation
        if (confirmation.way == Way.COUNTDOWN) guard.onCountedDown(confirmation)
        return when {
            decision == Decision.DENIED && confirmation.way == Way.COUNTDOWN -> refused("The owner cancelled it, so nothing was done")
            decision == Decision.DENIED -> refused("The owner said no, so nothing was done")
            decision == Decision.UNCLEAR -> refused("The owner gave no clear answer, so nothing was done")
            latest == null || !same -> refused("The screen changed during the countdown, so nothing was done")
            else -> Clearance.Granted(latest)
        }
    }

    private fun refused(reason: String) = Clearance.Refused(ActionResult.Failed(reason))

    private suspend fun act(action: AgentAction, screen: ScreenSnapshot, preferGesture: Boolean): ActionResult = when (action) {
        is AgentAction.AskUser -> {
            val handsOn = ownersPart || screen.hidden || screen.nodes.values.any { it.password }
            val answer = host.ask(action.question, handsOn)
            turnedDown.clear()
            ActionResult.Ok("the user answered \"$answer\"")
        }
        is AgentAction.Wait -> untilCorrected { phone.perform(action, screen) } ?: ActionResult.Ok("cut short by the owner")
        else -> phone.perform(action, screen, preferGesture)
    }

    private fun outcome(action: AgentAction, result: ActionResult, changed: Boolean): String = when (result) {
        is ActionResult.Failed -> "failed. ${result.reason}"
        is ActionResult.Ok -> {
            val quiet = action is AgentAction.Wait || action is AgentAction.AskUser
            (result.note ?: "done") + if (changed || quiet) "" else ", but the screen did not change"
        }
    }

    private fun hasNewCorrections() = host.corrections.value.size > corrections.size

    // The step number tells the model what "the other one" refers to.
    private fun takeCorrections(): Boolean {
        val new = host.corrections.value.drop(corrections.size)
        if (new.isNotEmpty()) turnedDown.clear()
        new.forEach { corrections += if (history.isEmpty()) it else "$it (said after action ${history.size})" }
        return new.isNotEmpty()
    }

    // Null means the owner spoke first, and the work was cancelled.
    private suspend fun <T : Any> untilCorrected(work: suspend () -> T): T? = coroutineScope {
        val running = async { work() }
        val correction = async { host.corrections.first { it.size > corrections.size } }
        select<T?> {
            running.onAwait { it }
            correction.onAwait { null }
        }.also {
            running.cancel()
            correction.cancel()
        }
    }

    private companion object {
        const val MAX_MISSES = 3
    }
}
