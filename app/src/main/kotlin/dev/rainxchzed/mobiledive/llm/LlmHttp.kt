package dev.rainxchzed.mobiledive.llm

import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// Requests carry the API key and screen text, so nothing here is ever logged.
class LlmHttp(private val http: HttpClient) {

    suspend fun post(
        url: String,
        headers: Map<String, String>,
        body: JsonObject,
        parse: (JsonObject) -> LlmResult,
    ): LlmResult {
        repeat(MAX_RETRIES) { attempt ->
            val outcome = attempt(url, headers, body, parse)
            if (outcome.retryAfterMillis == null) return outcome.result
            delay(outcome.retryAfterMillis.coerceAtMost(MAX_BACKOFF_MILLIS) * (attempt + 1))
        }
        return attempt(url, headers, body, parse).result
    }

    private class Outcome(val result: LlmResult, val retryAfterMillis: Long? = null)

    private suspend fun attempt(
        url: String,
        headers: Map<String, String>,
        body: JsonObject,
        parse: (JsonObject) -> LlmResult,
    ): Outcome = try {
        val response = http.post(url) {
            headers.forEach { (name, value) -> header(name, value) }
            setBody(TextContent(body.toString(), ContentType.Application.Json))
        }
        val text = response.bodyAsText()
        if (response.status.value in 200..299) {
            Outcome(Json.parseToJsonElement(text).asObject()?.let(parse) ?: LlmResult.Failure(LlmError.Unreadable))
        } else {
            Outcome(LlmResult.Failure(errorFor(response.status.value, text)), retryDelay(response))
        }
    } catch (_: IOException) {
        Outcome(LlmResult.Failure(LlmError.Offline), BACKOFF_MILLIS)
    } catch (_: SerializationException) {
        Outcome(LlmResult.Failure(LlmError.Unreadable))
    }

    private fun retryDelay(response: HttpResponse): Long? {
        val status = response.status.value
        if (status != 429 && status < 500) return null
        return response.headers["retry-after"]?.toLongOrNull()?.times(1_000) ?: BACKOFF_MILLIS
    }

    private fun errorFor(status: Int, body: String): LlmError = when {
        status == 401 -> LlmError.BadKey
        status == 402 -> LlmError.NoCredit
        status == 404 -> LlmError.NotFound
        status == 429 -> LlmError.RateLimited
        status >= 500 -> LlmError.ServerBusy
        else -> LlmError.Rejected(status, errorMessage(body))
    }

    // Both API families answer with {"error": {"message": ...}}, and some servers with {"error": "..."}.
    private fun errorMessage(body: String): String {
        val error = try {
            Json.parseToJsonElement(body).asObject()?.get("error")
        } catch (_: SerializationException) {
            null
        }
        val message = error.asObject()?.text("message") ?: (error as? JsonPrimitive)?.contentOrNull
        return message.orEmpty().take(MAX_MESSAGE)
    }

    private companion object {
        const val MAX_RETRIES = 2
        const val BACKOFF_MILLIS = 1_500L
        const val MAX_BACKOFF_MILLIS = 20_000L
        const val MAX_MESSAGE = 300
    }
}

internal fun JsonElement?.asObject(): JsonObject? = this as? JsonObject

internal fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull

internal fun JsonObject.long(key: String): Long = text(key)?.toLongOrNull() ?: 0
