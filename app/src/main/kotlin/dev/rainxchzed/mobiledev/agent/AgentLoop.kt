package dev.rainxchzed.mobiledev.agent

import dev.rainxchzed.mobiledev.accessibility.ScreenSnapshot
import dev.rainxchzed.mobiledev.llm.LlmClient
import dev.rainxchzed.mobiledev.llm.LlmResult
import dev.rainxchzed.mobiledev.llm.TokenUsage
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

    suspend fun ask(question: String): String
}

class AgentLoop(
    private val phone: Phone,
    private val llm: LlmClient,
    private val host: AgentHost,
    private val maxSteps: Int,
) {
    private val history = mutableListOf<String>()
    private val corrections = mutableListOf<String>()
    private var tapWithoutEffect: String? = null

    suspend fun run(goal: String): AgentOutcome {
        host.onStatus(AgentStatus.ReadingScreen)
        var screen = phone.readScreen() ?: return AgentOutcome.ServiceOff
        var misses = 0
        var turns = 0
        while (true) {
            val waited = host.awaitResumed()
            if (takeCorrections() || waited) screen = phone.readScreen() ?: return AgentOutcome.ServiceOff
            if (turns == maxSteps) return AgentOutcome.OutOfSteps(maxSteps)
            host.onStatus(AgentStatus.Thinking)
            val request = AgentPrompt.request(goal, corrections, history, screen.text)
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
                    // A question is spoken by itself, so words before it would only delay it.
                    if (parsed.action !is AgentAction.AskUser) parsed.say?.let(host::onSay)
                    screen = step(parsed.action, screen) ?: return AgentOutcome.ServiceOff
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

    private suspend fun step(action: AgentAction, screen: ScreenSnapshot): ScreenSnapshot? {
        val what = action.describe(screen)
        host.onStatus(action.status(screen))
        val result = when (action) {
            is AgentAction.AskUser -> ActionResult.Ok("the user answered \"${host.ask(action.question)}\"")
            is AgentAction.Wait -> untilCorrected { phone.perform(action, screen) } ?: ActionResult.Ok("cut short by the owner")
            else -> phone.perform(action, screen, preferGesture = action is AgentAction.Tap && what == tapWithoutEffect)
        }
        host.onStatus(AgentStatus.ReadingScreen)
        val next = phone.readScreen() ?: return null
        val changed = next.text != screen.text
        tapWithoutEffect = what.takeIf { action is AgentAction.Tap && !changed }
        val entry = "$what: ${outcome(action, result, changed)}"
        history += entry
        host.onStep(entry)
        return next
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
