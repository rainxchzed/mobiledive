package dev.rainxchzed.mobiledive.agent

import dev.rainxchzed.mobiledive.llm.LlmClient
import dev.rainxchzed.mobiledive.safety.PhoneFacts
import dev.rainxchzed.mobiledive.safety.SafetyRules

class TaskSetup(
    val client: LlmClient,
    val rules: SafetyRules,
    val facts: PhoneFacts,
    val maxSteps: Int,
    val tokenBudget: Int,
)

// Reads the settings fresh for every task, and returns null when no provider is set up.
fun interface TaskSetups {
    suspend fun read(): TaskSetup?
}
