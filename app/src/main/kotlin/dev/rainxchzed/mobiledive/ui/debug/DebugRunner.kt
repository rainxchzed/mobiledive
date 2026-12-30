package dev.rainxchzed.mobiledive.ui.debug

import dev.rainxchzed.mobiledive.accessibility.ScreenSnapshot
import dev.rainxchzed.mobiledive.agent.AgentAction
import dev.rainxchzed.mobiledive.agent.Phone
import dev.rainxchzed.mobiledive.data.DebugLog

class DebugRunner(private val phone: Phone) {
    suspend fun snapshot(): String = (phone.readScreen()?.text ?: "Service is off").also(DebugLog::write)

    // The target is a node id, or part of a label so a test does not need a snapshot first.
    suspend fun run(target: String, action: (String) -> AgentAction): String {
        val before = phone.readScreen() ?: return "Service is off"
        val resolved = action(resolve(before, target))
        val result = phone.perform(resolved, before)
        val after = phone.readScreen()?.text
        return "$resolved\n$result\nchanged=${after != before.text}\n$after".also(DebugLog::write)
    }

    private fun resolve(screen: ScreenSnapshot, target: String): String =
        if (target in screen.nodes) target
        else screen.nodes.entries.firstOrNull { it.value.label?.contains(target, ignoreCase = true) == true }?.key ?: target
}
