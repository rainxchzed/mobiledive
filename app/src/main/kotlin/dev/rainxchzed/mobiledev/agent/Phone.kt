package dev.rainxchzed.mobiledev.agent

import dev.rainxchzed.mobiledev.accessibility.ScreenSnapshot
import dev.rainxchzed.mobiledev.data.InstalledApp

interface Phone {
    suspend fun readScreen(): ScreenSnapshot?

    suspend fun findApp(name: String): InstalledApp?

    // Runs the action, then waits for the screen to settle.
    suspend fun perform(action: AgentAction, screen: ScreenSnapshot, preferGesture: Boolean = false): ActionResult
}
