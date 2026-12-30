package dev.rainxchzed.mobiledive.voice

import dev.rainxchzed.mobiledive.agent.AgentOutcome
import dev.rainxchzed.mobiledive.agent.AgentStatus
import dev.rainxchzed.mobiledive.agent.Limit
import dev.rainxchzed.mobiledive.agent.Spent
import dev.rainxchzed.mobiledive.safety.Confirmation
import kotlinx.coroutines.flow.StateFlow

enum class MicLook { OFF, LISTENING, WORKING, SPEAKING }

sealed interface Card {
    data class Working(val status: AgentStatus) : Card
    data class Asking(val question: String, val typing: Boolean, val handsOn: Boolean) : Card
    data class Confirming(val confirmation: Confirmation) : Card
    data class CountingDown(val confirmation: Confirmation, val secondsLeft: Int) : Card
    data class KeepGoing(val limit: Limit) : Card
    data class Result(val outcome: AgentOutcome) : Card
    data class Problem(val problem: VoiceProblem) : Card
    data object NothingHeard : Card
}

data class ConversationState(
    val open: Boolean = false,
    val mic: MicLook = MicLook.LISTENING,
    // The words so far while the owner is talking, and null when they are quiet.
    val hearing: String? = null,
    val card: Card? = null,
    val running: Boolean = false,
    val steps: Int = 0,
    val spent: Spent = Spent(),
) {
    val typing: Boolean get() = (card as? Card.Asking)?.typing == true

    // The screen may sleep while the owner is being asked something, but not in the middle of the work.
    val keepsScreenOn: Boolean get() = running && (card is Card.Working || card is Card.CountingDown)
}

interface SpeechOutput {
    val speaking: StateFlow<Boolean>

    fun prepare()

    // Queues a line and returns at once.
    fun say(text: String)

    // Returns when the line is over, and false if it could not be spoken.
    suspend fun speak(text: String): Boolean

    fun stop()
}

// The sound and vibration around holding the pill.
interface HoldCue {
    fun prepare()

    fun hold()

    fun play()

    fun letGo()
}

// What a conversation needs to know about the phone around it.
interface OwnerPhone {
    fun onConversationStart()

    fun onConversationEnd()

    suspend fun language(): String

    // Milliseconds on the same clock as lastTouchAt.
    fun now(): Long

    fun lastTouchAt(): Long

    fun isAwake(): Boolean

    fun textOf(outcome: AgentOutcome): String

    fun textOf(limit: Limit): String
}
