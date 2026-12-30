package dev.rainxchzed.mobiledev.ui.common

import android.content.res.Resources
import dev.rainxchzed.mobiledev.R
import dev.rainxchzed.mobiledev.agent.AgentOutcome
import dev.rainxchzed.mobiledev.agent.AgentStatus
import dev.rainxchzed.mobiledev.agent.GlobalKey
import dev.rainxchzed.mobiledev.agent.ScrollDirection
import dev.rainxchzed.mobiledev.llm.LlmError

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
    is AgentStatus.Pressing -> resources.getString(
        when (key) {
            GlobalKey.BACK -> R.string.status_back
            GlobalKey.HOME -> R.string.status_home
            GlobalKey.RECENTS -> R.string.status_recents
            GlobalKey.NOTIFICATIONS -> R.string.status_notifications
        },
    )
}

fun AgentOutcome.text(resources: Resources): String = when (this) {
    is AgentOutcome.Finished -> summary
    is AgentOutcome.OutOfSteps -> resources.getString(R.string.outcome_out_of_steps, steps)
    is AgentOutcome.Failed -> error.text(resources)
    AgentOutcome.Stopped -> resources.getString(R.string.outcome_stopped)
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
