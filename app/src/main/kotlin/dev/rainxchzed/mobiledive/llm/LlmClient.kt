package dev.rainxchzed.mobiledive.llm

import kotlinx.serialization.json.JsonObject

interface LlmClient {
    suspend fun next(request: LlmRequest): LlmResult
}

data class LlmRequest(val system: String, val user: String, val tools: List<ToolSpec>)

data class ToolSpec(val name: String, val description: String, val parameters: JsonObject)

data class ToolCall(val name: String, val arguments: JsonObject)

data class LlmReply(val toolCall: ToolCall?, val text: String?, val usage: TokenUsage)

data class TokenUsage(val input: Long = 0, val output: Long = 0) {
    val total: Long get() = input + output

    operator fun plus(other: TokenUsage) = TokenUsage(input + other.input, output + other.output)
}

sealed interface LlmResult {
    val usage: TokenUsage

    data class Success(val reply: LlmReply) : LlmResult {
        override val usage get() = reply.usage
    }

    data class Failure(val error: LlmError, override val usage: TokenUsage = TokenUsage()) : LlmResult
}

sealed interface LlmError {
    data object NotConfigured : LlmError
    data object BadKey : LlmError
    data object NoCredit : LlmError
    data object NotFound : LlmError
    data object RateLimited : LlmError
    data object ServerBusy : LlmError
    data object Offline : LlmError
    data object Refused : LlmError
    data object Unreadable : LlmError
    data class Rejected(val status: Int, val message: String) : LlmError
}
