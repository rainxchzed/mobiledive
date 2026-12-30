package dev.rainxchzed.mobiledive.llm

import io.ktor.http.Url
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

class OpenAiCompatibleClient(
    private val http: LlmHttp,
    private val baseUrl: String,
    private val apiKey: String,
    private val model: String,
) : LlmClient {

    override suspend fun next(request: LlmRequest): LlmResult {
        val headers = if (apiKey.isBlank()) emptyMap() else mapOf("Authorization" to "Bearer $apiKey")
        return http.post("$baseUrl/chat/completions", headers, body(request), ::parse)
    }

    internal fun body(request: LlmRequest): JsonObject = buildJsonObject {
        put("model", model)
        put("tool_choice", "auto")
        if (Url(baseUrl).host == OPENROUTER) {
            // Without a limit, OpenRouter reserves credit for a very long answer and refuses small balances.
            put("max_tokens", MAX_TOKENS)
            // Picking the next tap needs little thought, and the default level makes every step slower.
            if (model.startsWith("anthropic/")) putJsonObject("reasoning") { put("effort", "low") }
        }
        putJsonArray("messages") {
            add(message("system", request.system))
            add(message("user", request.user))
        }
        putJsonArray("tools") {
            request.tools.forEach { tool ->
                add(
                    buildJsonObject {
                        put("type", "function")
                        putJsonObject("function") {
                            put("name", tool.name)
                            put("description", tool.description)
                            put("parameters", tool.parameters)
                        }
                    },
                )
            }
        }
    }

    private fun message(role: String, content: String) = buildJsonObject {
        put("role", role)
        put("content", content)
    }

    internal fun parse(json: JsonObject): LlmResult {
        val usage = json["usage"].asObject()?.let { TokenUsage(it.long("prompt_tokens"), it.long("completion_tokens")) }
            ?: TokenUsage()
        val choice = (json["choices"] as? JsonArray)?.firstOrNull().asObject()
            ?: return LlmResult.Failure(LlmError.Unreadable, usage)
        val message = choice["message"].asObject()
        if (choice.text("finish_reason") == "content_filter" || message?.text("refusal") != null) {
            return LlmResult.Failure(LlmError.Refused, usage)
        }
        val function = (message?.get("tool_calls") as? JsonArray)?.firstOrNull().asObject()?.get("function").asObject()
        val arguments = function?.let { arguments(it["arguments"]) }
        val call = if (arguments == null || choice.text("finish_reason") == "length") null
        else ToolCall(function.text("name").orEmpty(), arguments)
        return LlmResult.Success(LlmReply(call, message?.text("content")?.ifBlank { null }, usage))
    }

    // The API sends arguments as a JSON string, but some local servers send the object itself.
    private fun arguments(raw: JsonElement?): JsonObject? = when (raw) {
        is JsonObject -> raw
        is JsonPrimitive -> try {
            Json.parseToJsonElement(raw.contentOrNull.orEmpty().ifBlank { "{}" }).asObject()
        } catch (_: SerializationException) {
            null
        }
        else -> null
    }

    private companion object {
        const val OPENROUTER = "openrouter.ai"
        const val MAX_TOKENS = 8_000
    }
}
