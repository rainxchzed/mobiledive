package dev.rainxchzed.mobiledive.ui.common

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.rainxchzed.mobiledive.R
import dev.rainxchzed.mobiledive.agent.AgentOutcome
import dev.rainxchzed.mobiledive.agent.AgentStatus
import dev.rainxchzed.mobiledive.agent.GlobalKey
import dev.rainxchzed.mobiledive.agent.Limit
import dev.rainxchzed.mobiledive.agent.ScrollDirection
import dev.rainxchzed.mobiledive.agent.SwipeDirection
import dev.rainxchzed.mobiledive.llm.LlmError
import dev.rainxchzed.mobiledive.voice.SpokenText
import dev.rainxchzed.mobiledive.voice.VoiceProblem

fun AgentStatus.text(resources: Resources): String = when (this) {
    AgentStatus.Idle -> ""
    AgentStatus.ReadingScreen -> resources.getString(R.string.status_reading)
    AgentStatus.Thinking -> resources.getString(R.string.status_thinking)
    AgentStatus.Waiting -> resources.getString(R.string.status_waiting)
    AgentStatus.WaitingForYou -> resources.getString(R.string.status_waiting_for_you)
    is AgentStatus.Tapping -> resources.getString(R.string.status_tapping, label)
    is AgentStatus.Holding -> resources.getString(R.string.status_holding, label)
    is AgentStatus.Typing -> resources.getString(R.string.status_typing, label)
    is AgentStatus.OpeningApp -> resources.getString(R.string.status_opening, name)
    is AgentStatus.Scrolling -> resources.getString(
        when (direction) {
            ScrollDirection.UP -> R.string.status_scrolling_up
            ScrollDirection.DOWN -> R.string.status_scrolling_down
            ScrollDirection.LEFT -> R.string.status_scrolling_left
            ScrollDirection.RIGHT -> R.string.status_scrolling_right
        },
    )
    is AgentStatus.Swiping -> resources.getString(
        when (direction) {
            SwipeDirection.UP -> R.string.status_swiping_up
            SwipeDirection.DOWN -> R.string.status_swiping_down
        },
    )
    is AgentStatus.Pressing -> resources.getString(
        when (key) {
            GlobalKey.BACK -> R.string.status_back
            GlobalKey.HOME -> R.string.status_home
            GlobalKey.RECENTS -> R.string.status_recents
            GlobalKey.NOTIFICATIONS -> R.string.status_notifications
        },
    )
}

@Composable
fun VoiceProblem.text(): String = stringResource(
    when (this) {
        VoiceProblem.NO_PERMISSION -> R.string.voice_no_permission
        VoiceProblem.NO_RECOGNIZER -> R.string.voice_no_recognizer
        VoiceProblem.LANGUAGE -> R.string.voice_language
        VoiceProblem.OFFLINE -> R.string.voice_offline
        VoiceProblem.FAILED -> R.string.voice_failed
    },
)

fun Limit.text(resources: Resources): String = when (this) {
    is Limit.Steps -> resources.getQuantityString(R.plurals.limit_steps, count, count)
    Limit.Tokens -> resources.getString(R.string.limit_tokens)
}

fun AgentOutcome.text(resources: Resources): String = when (this) {
    is AgentOutcome.Finished -> SpokenText.plain(summary)
    is AgentOutcome.OutOfSteps -> resources.getQuantityString(R.plurals.outcome_out_of_steps, steps, steps)
    AgentOutcome.OutOfTokens -> resources.getString(R.string.outcome_out_of_tokens)
    is AgentOutcome.Failed -> error.text(resources)
    AgentOutcome.Stopped -> resources.getString(R.string.outcome_stopped)
    AgentOutcome.Goodbye -> resources.getString(R.string.outcome_goodbye)
    AgentOutcome.ServiceOff -> resources.getString(R.string.outcome_service_off)
    AgentOutcome.NoAction -> resources.getString(R.string.outcome_no_action)
    AgentOutcome.Crashed -> resources.getString(R.string.outcome_crashed)
}

fun LlmError.text(resources: Resources): String = when (this) {
    LlmError.NotConfigured -> resources.getString(R.string.error_not_configured)
    LlmError.BadKey -> resources.getString(R.string.error_bad_key)
    LlmError.NoCredit -> resources.getString(R.string.error_no_credit)
    LlmError.NotFound -> resources.getString(R.string.error_not_found)
    LlmError.RateLimited -> resources.getString(R.string.error_rate_limited)
    LlmError.ServerBusy -> resources.getString(R.string.error_server_busy)
    LlmError.Offline -> resources.getString(R.string.error_offline)
    LlmError.Refused -> resources.getString(R.string.error_refused)
    LlmError.Unreadable -> resources.getString(R.string.error_unreadable)
    is LlmError.Rejected -> resources.getString(R.string.error_rejected, status, message).trim()
}
