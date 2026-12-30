package dev.rainxchzed.mobiledive.agent

import dev.rainxchzed.mobiledive.accessibility.ScreenSnapshot
import dev.rainxchzed.mobiledive.data.InstalledApp

interface Phone {
    suspend fun readScreen(): ScreenSnapshot?

    suspend fun findApp(name: String): InstalledApp?

    // True while the notification shade, or the recent apps or a dialog that an earlier action opened, is in front.
    suspend fun isCovered(): Boolean

    // Runs the action, then waits for the screen to settle.
    suspend fun perform(action: AgentAction, screen: ScreenSnapshot, preferGesture: Boolean = false): ActionResult
}
