package dev.rainxchzed.mobiledive.agent

import dev.rainxchzed.mobiledive.data.DebugLog
import dev.rainxchzed.mobiledive.llm.LlmClient
import dev.rainxchzed.mobiledive.llm.LlmRequest
import dev.rainxchzed.mobiledive.llm.LlmResult
import dev.rainxchzed.mobiledive.safety.SafetyGuard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async

// The first answer of a task, asked for while the owner may still go on talking. It only looks at the screen.
// It counts only for exactly the same request, so more words or a changed screen make it worthless.
class EarlyAnswer(scope: CoroutineScope, private val phone: Phone, question: suspend () -> Question?) {
    class Question(val client: LlmClient, val guard: SafetyGuard, val goal: String, val past: List<PastTask>)

    private class Asked(val client: LlmClient, val request: LlmRequest)

    private val asked = scope.async { orNull { question()?.let { ask(it) } } }
    private val answer = scope.async { asked.await()?.let { orNull { it.client.next(it.request) } } }

    // The task closes what covers the screen first, and then it sees another one.
    private suspend fun ask(question: Question): Asked? {
        val screen = if (phone.isCovered()) null else phone.readScreen()?.let(question.guard::visible)
        return screen?.let { Asked(question.client, AgentPrompt.request(question.goal, emptyList(), emptyList(), it.text, question.past)) }
    }

    // A question that nobody needs any more could hold up the next one.
    fun cancel() {
        asked.cancel()
        answer.cancel()
    }

    fun before(client: LlmClient) = object : LlmClient {
        private var first = true

        override suspend fun next(request: LlmRequest): LlmResult {
            val isFirst = first
            first = false
            return (if (isFirst) answerTo(request) else null) ?: client.next(request)
        }
    }

    private suspend fun answerTo(request: LlmRequest): LlmResult? = try {
        val old = answer.isCompleted
        val result = if (asked.await()?.request == request) answer.await() else null
        DebugLog.write("Timing, early answer: ${if (result == null) "dropped" else "used"}")
        // A failure from before the task began says nothing about now.
        result.takeUnless { old && it is LlmResult.Failure }
    } finally {
        cancel()
    }

    // Whatever breaks here, the task asks again itself.
    private suspend fun <T> orNull(work: suspend () -> T?): T? = try {
        work()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        DebugLog.write(failure.stackTraceToString())
        null
    }
}
