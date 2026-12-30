package dev.rainxchzed.mobiledev.agent

import dev.rainxchzed.mobiledev.accessibility.ScreenSnapshot
import dev.rainxchzed.mobiledev.llm.LlmClient
import dev.rainxchzed.mobiledev.llm.LlmResult
import dev.rainxchzed.mobiledev.llm.TokenUsage

interface AgentHost {
    fun onStatus(status: AgentStatus)

    fun onUsage(usage: TokenUsage)

    fun onStep(entry: String)

    suspend fun ask(question: String): String
}

class AgentLoop(
    private val phone: Phone,
    private val llm: LlmClient,
    private val host: AgentHost,
    private val maxSteps: Int,
) {
    private val history = mutableListOf<String>()
    private var tapWithoutEffect: String? = null

    suspend fun run(goal: String): AgentOutcome {
        host.onStatus(AgentStatus.ReadingScreen)
        var screen = phone.readScreen() ?: return AgentOutcome.ServiceOff
        var misses = 0
        repeat(maxSteps) {
            host.onStatus(AgentStatus.Thinking)
            val reply = when (val result = llm.next(AgentPrompt.request(goal, history, screen.text))) {
                is LlmResult.Failure -> {
                    host.onUsage(result.usage)
                    return AgentOutcome.Failed(result.error)
                }
                is LlmResult.Success -> result.reply
            }
            host.onUsage(reply.usage)
            when (val parsed = reply.toolCall?.let(AgentTools::parse)) {
                is AgentTools.Parsed.Valid -> {
                    misses = 0
                    if (parsed.action is AgentAction.Done) return AgentOutcome.Finished(parsed.action.summary)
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
        return AgentOutcome.OutOfSteps(maxSteps)
    }

    private suspend fun step(action: AgentAction, screen: ScreenSnapshot): ScreenSnapshot? {
        val what = action.describe(screen)
        host.onStatus(action.status(screen))
        val result = if (action is AgentAction.AskUser) {
            ActionResult.Ok("the user answered \"${host.ask(action.question)}\"")
        } else {
            phone.perform(action, screen, preferGesture = action is AgentAction.Tap && what == tapWithoutEffect)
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

    private companion object {
        const val MAX_MISSES = 3
    }
}
