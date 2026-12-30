package dev.rainxchzed.mobiledive.llm

import dev.rainxchzed.mobiledive.agent.AgentPrompt
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpStatusCode
import java.io.IOException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LlmClientsTest {
    private val request = AgentPrompt.request("open clock", emptyList(), emptyList(), "App: Example")
    private var sent: JsonObject? = null
    private var url = ""
    private var headers = emptyMap<String, String>()
    private var calls = 0

    private fun http(status: HttpStatusCode, body: String) = LlmHttp(
        HttpClient(
            MockEngine { data ->
                calls++
                sent = Json.parseToJsonElement(data.body.toByteArray().decodeToString()).jsonObject
                url = data.url.toString()
                headers = data.headers.entries().associate { it.key to it.value.first() }
                respond(body, status)
            },
        ),
    )

    private fun anthropic(body: String, status: HttpStatusCode = HttpStatusCode.OK, model: String = AnthropicClient.SONNET) =
        AnthropicClient(http(status, body), "secret", model)

    private fun compatible(body: String, status: HttpStatusCode = HttpStatusCode.OK, key: String = "secret") =
        OpenAiCompatibleClient(http(status, body), "https://example.com/v1", key, "some-model")

    private fun sentTo(baseUrl: String, model: String = "some-model") =
        OpenAiCompatibleClient(http(HttpStatusCode.OK, "{}"), baseUrl, "secret", model).body(request)

    private fun reply(result: LlmResult) = (result as LlmResult.Success).reply

    private fun error(result: LlmResult) = (result as LlmResult.Failure).error

    @Test
    fun `anthropic reads the tool call past a thinking block and counts cached tokens`() = runTest {
        val body = """{"stop_reason":"tool_use","content":[{"type":"thinking","thinking":"","signature":"x"},
            {"type":"tool_use","id":"t1","name":"tap","input":{"id":"n4"}}],
            "usage":{"input_tokens":50,"cache_creation_input_tokens":0,"cache_read_input_tokens":900,"output_tokens":30}}"""
        val reply = reply(anthropic(body).next(request))
        assertEquals("tap", reply.toolCall?.name)
        assertEquals("n4", reply.toolCall?.arguments?.get("id")?.jsonPrimitive?.content)
        assertEquals(TokenUsage(950, 30), reply.usage)
    }

    @Test
    fun `anthropic asks for one strict tool call and never forces it`() = runTest {
        anthropic("""{"stop_reason":"end_turn","content":[]}""").next(request)
        val body = sent!!
        assertEquals("https://api.anthropic.com/v1/messages", url)
        assertEquals("secret", headers["x-api-key"])
        assertEquals("""{"type":"auto","disable_parallel_tool_use":true}""", body["tool_choice"].toString())
        assertTrue(body["tools"]!!.jsonArray.all { it.jsonObject["strict"].toString() == "true" })
        assertNull(body["temperature"])
        assertNull(body["thinking"])
    }

    @Test
    fun `anthropic asks for a refusal fallback on Sonnet only`() = runTest {
        anthropic("""{"content":[]}""").next(request)
        assertEquals("default", sent!!["fallbacks"]?.jsonPrimitive?.content)
        assertTrue("anthropic-beta" in headers)
        anthropic("""{"content":[]}""", model = AnthropicClient.HAIKU).next(request)
        assertNull(sent!!["fallbacks"])
        assertTrue("anthropic-beta" !in headers)
    }

    @Test
    fun `anthropic never runs a call that was cut off`() = runTest {
        val body = """{"stop_reason":"max_tokens","content":[{"type":"tool_use","name":"tap","input":{"id":"n4"}}]}"""
        assertNull(reply(anthropic(body).next(request)).toolCall)
    }

    @Test
    fun `anthropic reports a refusal`() = runTest {
        assertEquals(LlmError.Refused, error(anthropic("""{"stop_reason":"refusal","content":[]}""").next(request)))
    }

    @Test
    fun `compatible reads arguments sent as text or as an object`() = runTest {
        fun body(arguments: String) = """{"choices":[{"finish_reason":"tool_calls","message":{"content":null,
            "tool_calls":[{"id":"1","type":"function","function":{"name":"tap","arguments":$arguments}}]}}],
            "usage":{"prompt_tokens":70,"completion_tokens":9}}"""
        listOf("\"{\\\"id\\\":\\\"n4\\\"}\"", """{"id":"n4"}""").forEach { arguments ->
            val reply = reply(compatible(body(arguments)).next(request))
            assertEquals("n4", reply.toolCall?.arguments?.get("id")?.jsonPrimitive?.content)
            assertEquals(TokenUsage(70, 9), reply.usage)
        }
    }

    @Test
    fun `compatible posts to chat completions with a bearer key`() = runTest {
        compatible("""{"choices":[{"message":{"content":"hi"}}]}""").next(request)
        assertEquals("https://example.com/v1/chat/completions", url)
        assertEquals("Bearer secret", headers["Authorization"])
        assertEquals("some-model", sent!!["model"]?.jsonPrimitive?.content)
        compatible("""{"choices":[{"message":{"content":"hi"}}]}""", key = "").next(request)
        assertTrue("Authorization" !in headers)
    }

    @Test
    fun `only OpenRouter gets an answer limit`() {
        assertEquals("8000", sentTo("https://openrouter.ai/api/v1")["max_tokens"]?.jsonPrimitive?.content)
        assertNull(sentTo("https://example.com/v1")["max_tokens"])
    }

    @Test
    fun `Claude thinks briefly on OpenRouter`() {
        val claude = sentTo("https://openrouter.ai/api/v1", "anthropic/claude-sonnet-5.6")
        assertEquals("low", claude["reasoning"]?.jsonObject?.get("effort")?.jsonPrimitive?.content)
        assertNull(sentTo("https://openrouter.ai/api/v1")["reasoning"])
        assertNull(sentTo("https://example.com/v1", "anthropic/claude-sonnet-5.6")["reasoning"])
    }

    @Test
    fun `only Claude on OpenRouter is asked to keep the instructions, never the screen`() {
        val claude = sentTo("https://openrouter.ai/api/v1", "anthropic/claude-sonnet-5.6")["messages"]!!.jsonArray
        val system = claude[0].jsonObject["content"]!!.jsonArray.single().jsonObject
        assertEquals(request.system, system["text"]?.jsonPrimitive?.content)
        assertEquals("""{"type":"ephemeral"}""", system["cache_control"].toString())
        assertEquals(request.user, claude[1].jsonObject["content"]?.jsonPrimitive?.content)
        listOf(
            sentTo("https://openrouter.ai/api/v1", OpenAiCompatibleClient.DEEPSEEK),
            sentTo("https://example.com/v1", "anthropic/claude-sonnet-5.6"),
        ).forEach { body ->
            assertEquals(request.system, body["messages"]!!.jsonArray[0].jsonObject["content"]?.jsonPrimitive?.content)
        }
    }

    @Test
    fun `DeepSeek thinks briefly and runs only on hosts that store nothing`() {
        for (model in listOf(OpenAiCompatibleClient.DEEPSEEK, "${OpenAiCompatibleClient.DEEPSEEK}:nitro")) {
            val body = sentTo("https://openrouter.ai/api/v1", model)
            assertEquals("low", body["reasoning"]?.jsonObject?.get("effort")?.jsonPrimitive?.content)
            assertEquals("""{"zdr":true,"order":["morph/fast","particle-ai/us/fast"]}""", body["provider"].toString())
        }
        assertNull(sentTo("https://openrouter.ai/api/v1", "anthropic/claude-sonnet-5.6")["provider"])
        assertNull(sentTo("https://example.com/v1", OpenAiCompatibleClient.DEEPSEEK)["provider"])
    }

    @Test
    fun `broken arguments count as no call`() = runTest {
        val body = """{"choices":[{"message":{"tool_calls":[{"function":{"name":"tap","arguments":"{\"id\":"}}]}}]}"""
        assertNull(reply(compatible(body).next(request)).toolCall)
    }

    @Test
    fun `maps http errors and does not retry the user's mistakes`() = runTest {
        assertEquals(LlmError.BadKey, error(anthropic("{}", HttpStatusCode.Unauthorized).next(request)))
        assertEquals(LlmError.NotFound, error(anthropic("{}", HttpStatusCode.NotFound).next(request)))
        val rejected = """{"type":"error","error":{"type":"invalid_request_error","message":"credit balance is too low"}}"""
        assertEquals(
            LlmError.Rejected(400, "credit balance is too low"),
            error(anthropic(rejected, HttpStatusCode.BadRequest).next(request)),
        )
        assertEquals(3, calls)
    }

    @Test
    fun `retries a busy server twice`() = runTest {
        assertEquals(LlmError.ServerBusy, error(anthropic("{}", HttpStatusCode(529, "Overloaded")).next(request)))
        assertEquals(3, calls)
    }

    @Test
    fun `reports no connection and unreadable answers`() = runTest {
        val offline = LlmHttp(HttpClient(MockEngine { throw IOException("no route") }))
        assertEquals(LlmError.Offline, error(AnthropicClient(offline, "k", AnthropicClient.SONNET).next(request)))
        assertEquals(LlmError.Unreadable, error(anthropic("<html>").next(request)))
    }
}
