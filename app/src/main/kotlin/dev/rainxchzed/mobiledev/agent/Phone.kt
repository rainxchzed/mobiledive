package dev.rainxchzed.mobiledev.agent

import dev.rainxchzed.mobiledev.accessibility.ScreenSnapshot

interface Phone {
    suspend fun readScreen(): ScreenSnapshot?

    // Runs the action, then waits for the screen to settle.
    suspend fun perform(action: AgentAction, screen: ScreenSnapshot, preferGesture: Boolean = false): ActionResult
}
