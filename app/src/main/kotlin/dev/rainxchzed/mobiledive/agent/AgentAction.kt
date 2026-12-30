package dev.rainxchzed.mobiledive.agent

enum class ScrollDirection { UP, DOWN, LEFT, RIGHT }

// Where the finger goes. Sideways is left out, because it deletes mails or starts calls in some apps.
enum class SwipeDirection { UP, DOWN }

enum class GlobalKey { BACK, HOME, RECENTS, NOTIFICATIONS }

sealed interface AgentAction {
    data class Tap(val id: String) : AgentAction
    data class LongPress(val id: String) : AgentAction
    data class Type(val id: String, val text: String, val submit: Boolean = false) : AgentAction
    data class Scroll(val id: String, val direction: ScrollDirection) : AgentAction
    // With an id the finger starts on that element, otherwise it crosses the middle of the screen.
    data class Swipe(val direction: SwipeDirection, val id: String? = null) : AgentAction
    data class Press(val key: GlobalKey) : AgentAction
    data class OpenApp(val name: String) : AgentAction
    data class Wait(val millis: Long) : AgentAction
    data class AskUser(val question: String) : AgentAction
    data class Done(val summary: String) : AgentAction
    data object EndConversation : AgentAction
}

val AgentAction.targetId: String?
    get() = when (this) {
        is AgentAction.Tap -> id
        is AgentAction.LongPress -> id
        is AgentAction.Type -> id
        is AgentAction.Scroll -> id
        is AgentAction.Swipe -> id
        else -> null
    }

sealed interface ActionResult {
    data class Ok(val note: String? = null) : ActionResult
    data class Failed(val reason: String) : ActionResult
}
