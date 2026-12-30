package dev.rainxchzed.mobiledive.agent

import dev.rainxchzed.mobiledive.accessibility.ScreenSerializer
import dev.rainxchzed.mobiledive.accessibility.ScreenSnapshot
import dev.rainxchzed.mobiledive.llm.LlmError

sealed interface AgentStatus {
    data object Idle : AgentStatus
    data object ReadingScreen : AgentStatus
    data object Thinking : AgentStatus
    data object Waiting : AgentStatus
    data object WaitingForYou : AgentStatus
    data class Tapping(val label: String) : AgentStatus
    data class Holding(val label: String) : AgentStatus
    data class Typing(val label: String) : AgentStatus
    data class Scrolling(val direction: ScrollDirection) : AgentStatus
    data class Swiping(val direction: SwipeDirection) : AgentStatus
    data class Pressing(val key: GlobalKey) : AgentStatus
    data class OpeningApp(val name: String) : AgentStatus
}

sealed interface AgentOutcome {
    data class Finished(val summary: String) : AgentOutcome
    data class OutOfSteps(val steps: Int) : AgentOutcome
    data object OutOfTokens : AgentOutcome
    data class Failed(val error: LlmError) : AgentOutcome
    data object Stopped : AgentOutcome
    data object Goodbye : AgentOutcome
    data object ServiceOff : AgentOutcome
    data object NoAction : AgentOutcome
    data object Crashed : AgentOutcome
}

fun AgentAction.status(screen: ScreenSnapshot): AgentStatus = when (this) {
    is AgentAction.Tap -> AgentStatus.Tapping(screen.nameOf(id))
    is AgentAction.LongPress -> AgentStatus.Holding(screen.nameOf(id))
    is AgentAction.Type -> AgentStatus.Typing(screen.nameOf(id))
    is AgentAction.Scroll -> AgentStatus.Scrolling(direction)
    is AgentAction.Swipe -> AgentStatus.Swiping(direction)
    is AgentAction.Press -> AgentStatus.Pressing(key)
    is AgentAction.OpenApp -> AgentStatus.OpeningApp(name)
    is AgentAction.Wait -> AgentStatus.Waiting
    is AgentAction.AskUser -> AgentStatus.WaitingForYou
    is AgentAction.Done, AgentAction.EndConversation -> AgentStatus.Idle
}

// One history line for the model. Ids are left out because they mean nothing on later screens.
fun AgentAction.describe(screen: ScreenSnapshot): String = when (this) {
    is AgentAction.Tap -> "tap \"${screen.nameOf(id)}\""
    is AgentAction.LongPress -> "long press \"${screen.nameOf(id)}\""
    is AgentAction.Type -> "type \"${ScreenSerializer.clean(text)}\" into \"${screen.nameOf(id)}\"" + if (submit) " and press Enter" else ""
    is AgentAction.Scroll -> "scroll ${direction.name.lowercase()} in \"${screen.nameOf(id)}\""
    is AgentAction.Swipe -> "swipe ${direction.name.lowercase()}" + if (id == null) "" else " on \"${screen.nameOf(id)}\""
    is AgentAction.Press -> key.name.lowercase()
    is AgentAction.OpenApp -> "open app \"$name\""
    is AgentAction.Wait -> "wait $millis ms"
    is AgentAction.AskUser -> "ask the user \"$question\""
    is AgentAction.Done -> "done"
    AgentAction.EndConversation -> "end the conversation"
}

fun ScreenSnapshot.nameOf(id: String): String = nodes[id]?.readableName()?.let(ScreenSerializer::clean) ?: id
