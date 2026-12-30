package dev.rainxchzed.mobiledive.llm

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

class AnthropicClient(
    private val http: LlmHttp,
    private val apiKey: String,
    private val model: String,
) : LlmClient {

    override suspend fun next(request: LlmRequest): LlmResult {
        val headers = buildMap {
            put("x-api-key", apiKey)
            put("anthropic-version", API_VERSION)
            if (model in FALLBACK_MODELS) put("anthropic-beta", FALLBACK_BETA)
        }
        return http.post(URL, headers, body(request), ::parse)
    }

    // This model family rejects a forced tool choice, so the prompt asks for the call instead.
    internal fun body(request: LlmRequest): JsonObject = buildJsonObject {
        put("model", model)
        put("max_tokens", MAX_TOKENS)
        if (model in FALLBACK_MODELS) put("fallbacks", "default")
        putJsonObject("output_config") { put("effort", "low") }
        putJsonObject("tool_choice") {
            put("type", "auto")
            put("disable_parallel_tool_use", true)
        }
        putJsonArray("system") {
            add(
                buildJsonObject {
                    put("type", "text")
                    put("text", request.system)
                    putJsonObject("cache_control") { put("type", "ephemeral") }
                },
            )
        }
        putJsonArray("tools") {
            request.tools.forEach { tool ->
                add(
                    buildJsonObject {
                        put("name", tool.name)
                        put("description", tool.description)
                        put("strict", true)
                        put("input_schema", tool.parameters)
                    },
                )
            }
        }
        putJsonArray("messages") {
            add(
                buildJsonObject {
                    put("role", "user")
                    put("content", request.user)
                },
            )
        }
    }

    internal fun parse(json: JsonObject): LlmResult {
        val usage = json["usage"].asObject()?.let {
            TokenUsage(
                input = it.long("input_tokens") + it.long("cache_creation_input_tokens") + it.long("cache_read_input_tokens"),
                output = it.long("output_tokens"),
            )
        } ?: TokenUsage()
        val stopReason = json.text("stop_reason")
        if (stopReason == "refusal") return LlmResult.Failure(LlmError.Refused, usage)
        val blocks = (json["content"] as? JsonArray).orEmpty().mapNotNull { it.asObject() }
        // Any other stop reason can leave a half-written call behind, which must not run.
        val call = blocks.firstOrNull { it.text("type") == "tool_use" }?.takeIf { stopReason == "tool_use" }
        return LlmResult.Success(
            LlmReply(
                toolCall = call?.let { ToolCall(it.text("name").orEmpty(), it["input"].asObject() ?: JsonObject(emptyMap())) },
                text = blocks.filter { it.text("type") == "text" }.mapNotNull { it.text("text") }.joinToString("\n").ifBlank { null },
                usage = usage,
            ),
        )
    }

    companion object {
        const val SONNET = "claude-sonnet-5-6"
        const val HAIKU = "claude-haiku-5-5"
        private const val URL = "https://api.anthropic.com/v1/messages"
        private const val API_VERSION = "2026-10-21"
        private const val MAX_TOKENS = 8_000
        private const val FALLBACK_BETA = "server-side-fallback-2026-07-01"
        private val FALLBACK_MODELS = setOf(SONNET)
    }
}
