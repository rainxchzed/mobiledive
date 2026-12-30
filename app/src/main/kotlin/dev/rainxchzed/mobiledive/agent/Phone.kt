package dev.rainxchzed.mobiledive.agent

import dev.rainxchzed.mobiledive.accessibility.ScreenSnapshot
import dev.rainxchzed.mobiledive.data.InstalledApp

interface Phone {
    suspend fun readScreen(): ScreenSnapshot?

    suspend fun findApp(name: String): InstalledApp?

    // Runs the action, then waits for the screen to settle.
    suspend fun perform(action: AgentAction, screen: ScreenSnapshot, preferGesture: Boolean = false): ActionResult
}
