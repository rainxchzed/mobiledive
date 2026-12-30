package dev.rainxchzed.mobiledive.llm

import dev.rainxchzed.mobiledive.data.SettingsRepository
import dev.rainxchzed.mobiledive.agent.AgentTools
import kotlinx.coroutines.flow.first

sealed interface ConnectionResult {
    data class Works(val tokens: Long) : ConnectionResult
    data object NoToolUse : ConnectionResult
    data class Failed(val error: LlmError) : ConnectionResult
}

// One small call that also proves the model can call a tool, which every task depends on.
class ConnectionTest(private val settings: SettingsRepository, private val clients: LlmClientFactory) {
    suspend fun run(): ConnectionResult {
        val client = clients.create(settings.settings.first()) ?: return ConnectionResult.Failed(LlmError.NotConfigured)
        val request = LlmRequest(
            system = "You check that a connection works. Answer with a tool call only.",
            user = "Call the done tool with the summary \"ok\".",
            tools = AgentTools.specs.filter { it.name == "done" },
        )
        return when (val result = client.next(request)) {
            is LlmResult.Failure -> ConnectionResult.Failed(result.error)
            is LlmResult.Success ->
                if (result.reply.toolCall?.name == "done") ConnectionResult.Works(result.reply.usage.total)
                else ConnectionResult.NoToolUse
        }
    }
}
