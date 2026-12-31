package dev.rainxchzed.mobiledive.voice

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TalkSessionTest {
    private class FakeRecognizer : Recognizer {
        lateinit var send: (RecognizerEvent) -> Unit
        var starts = 0
        var stops = 0
        var closed = false
        var onStop: () -> Unit = {}

        override fun start() {
            starts++
        }

        override fun stop() {
            stops++
            onStop()
        }

        override fun close() {
            closed = true
        }
    }

    private val recognizer = FakeRecognizer()
    private val session = TalkSession { _, onEvent -> recognizer.also { it.send = onEvent } }
    private val released = CompletableDeferred<Unit>()
    private val shown = mutableListOf<String>()

    private fun TestScope.listen() = async { session.listen("en-US", released) { shown += it } }.also { runCurrent() }

    private fun TestScope.hear(event: RecognizerEvent) {
        recognizer.send(event)
        runCurrent()
    }

    @Test
    fun `a pause never ends the turn`() = runTest {
        val turn = listen()
        hear(RecognizerEvent.Partial("open telegram"))
        hear(RecognizerEvent.Final("open Telegram"))
        assertEquals(2, recognizer.starts)
        repeat(3) {
            advanceTimeBy(5_000)
            hear(RecognizerEvent.Ended)
            advanceTimeBy(200)
        }
        assertEquals(5, recognizer.starts)
        assertFalse(turn.isCompleted)

        hear(RecognizerEvent.Partial("and write to"))
        recognizer.onStop = { recognizer.send(RecognizerEvent.Final("and write to mom")) }
        released.complete(Unit)
        assertEquals(Hearing.Heard("open Telegram and write to mom"), turn.await())
        assertTrue(recognizer.closed)
    }

    @Test
    fun `shows words as they come`() = runTest {
        val turn = listen()
        hear(RecognizerEvent.Partial("turn"))
        hear(RecognizerEvent.Final("turn on"))
        hear(RecognizerEvent.Partial("dark"))
        hear(RecognizerEvent.Partial(""))
        assertEquals(listOf("turn", "turn on", "turn on dark", "turn on dark"), shown)
        turn.cancel()
    }

    @Test
    fun `keeps a partial when the pass ends without a result`() = runTest {
        val turn = listen()
        hear(RecognizerEvent.Partial("set a timer"))
        hear(RecognizerEvent.Ended)
        released.complete(Unit)
        assertEquals(Hearing.Heard("set a timer"), turn.await())
    }

    @Test
    fun `does not wait after the release when nothing more is coming`() = runTest {
        val turn = listen()
        hear(RecognizerEvent.Final("go home"))
        released.complete(Unit)
        runCurrent()
        assertTrue(turn.isCompleted)
        assertEquals(0, recognizer.stops)
        assertEquals(0L, currentTime)
    }

    @Test
    fun `uses the partial when the last result never comes`() = runTest {
        val turn = listen()
        hear(RecognizerEvent.Partial("go back"))
        released.complete(Unit)
        assertEquals(Hearing.Heard("go back"), turn.await())
        assertEquals(2_000L, currentTime)
    }

    @Test
    fun `reports silence and failures`() = runTest {
        val silent = listen()
        recognizer.onStop = { recognizer.send(RecognizerEvent.Ended) }
        released.complete(Unit)
        assertEquals(Hearing.Nothing, silent.await())

        val failing = async { session.listen("en-US", CompletableDeferred()) {} }
        runCurrent()
        hear(RecognizerEvent.Failed(VoiceProblem.OFFLINE))
        assertEquals(Hearing.Failed(VoiceProblem.OFFLINE), failing.await())
    }

    @Test
    fun `gives up when the recognizer keeps failing at once`() = runTest {
        val turn = listen()
        repeat(20) {
            hear(RecognizerEvent.Ended)
            advanceTimeBy(200)
        }
        assertEquals(Hearing.Failed(VoiceProblem.FAILED), turn.await())
    }

    @Test
    fun `a timed listen ends with the first answer or when the time is over`() = runTest {
        val answer = async { session.listenFor("en-US", 8_000) }
        runCurrent()
        hear(RecognizerEvent.Partial("ye"))
        hear(RecognizerEvent.Final("yes"))
        assertEquals(Hearing.Heard("yes"), answer.await())

        val silence = async { session.listenFor("en-US", 8_000) }
        runCurrent()
        hear(RecognizerEvent.Ended)
        assertEquals(Hearing.Nothing, silence.await())
        assertEquals(8_000L, currentTime)
    }

    @Test
    fun `an open mic reports every sentence and keeps listening`() = runTest {
        val heard = mutableListOf<Talk>()
        val open = async { session.converse("en-US") { heard += it } }
        runCurrent()
        hear(RecognizerEvent.Partial("open"))
        hear(RecognizerEvent.Final("open the clock"))
        advanceTimeBy(1_000)
        hear(RecognizerEvent.Final("send it", sure = false))
        advanceTimeBy(1_000)
        hear(RecognizerEvent.Ended)
        advanceTimeBy(200)
        // Words without a final result are a guess.
        hear(RecognizerEvent.Partial("go"))
        hear(RecognizerEvent.Ended)
        advanceTimeBy(1_000)
        assertEquals(
            listOf(
                Talk.Hearing("open"),
                Talk.Hearing("open the clock", paused = true),
                Talk.Said("open the clock"),
                Talk.Hearing("send it", paused = true),
                Talk.Said("send it", sure = false),
                Talk.Silence,
                Talk.Hearing("go"),
                Talk.Hearing("go", paused = true),
                Talk.Said("go", sure = false),
            ),
            heard,
        )
        assertEquals(5, recognizer.starts)
        open.cancel()
        runCurrent()
        assertTrue(recognizer.closed)
    }

    @Test
    fun `an open mic joins the parts of a sentence and keeps them visible`() = runTest {
        val heard = mutableListOf<Talk>()
        val open = async { session.converse("en-US") { heard += it } }
        runCurrent()
        hear(RecognizerEvent.Final("open Telegram"))
        advanceTimeBy(700)
        // The voice comes before the first word, and that takes longer than the pause may.
        hear(RecognizerEvent.SpeechStarted)
        advanceTimeBy(1_500)
        hear(RecognizerEvent.Partial("and find"))
        advanceTimeBy(5_000)
        hear(RecognizerEvent.Final("and find my dad"))
        assertEquals(Talk.Hearing("open Telegram and find my dad", paused = true), heard.last())
        assertTrue(heard.none { it is Talk.Said })
        advanceTimeBy(801)
        assertEquals(Talk.Said("open Telegram and find my dad"), heard.last())
        open.cancel()
    }

    @Test
    fun `noise after a sentence holds it back only for a moment`() = runTest {
        val heard = mutableListOf<Talk>()
        val open = async { session.converse("en-US") { heard += it } }
        runCurrent()
        hear(RecognizerEvent.Final("open the clock"))
        advanceTimeBy(700)
        hear(RecognizerEvent.SpeechStarted)
        advanceTimeBy(1_000)
        hear(RecognizerEvent.Ended)
        hear(RecognizerEvent.SpeechStarted)
        advanceTimeBy(1_001)
        assertEquals(Talk.Said("open the clock"), heard.last())
        open.cancel()
    }

    @Test
    fun `an open mic survives a short failure but not a lasting one`() = runTest {
        val open = async { session.converse("en-US") {} }
        runCurrent()
        hear(RecognizerEvent.Failed(VoiceProblem.OFFLINE))
        advanceTimeBy(1_001)
        hear(RecognizerEvent.Partial("hi"))
        repeat(2) {
            hear(RecognizerEvent.Failed(VoiceProblem.OFFLINE))
            advanceTimeBy(1_001)
        }
        assertFalse(open.isCompleted)
        hear(RecognizerEvent.Failed(VoiceProblem.OFFLINE))
        assertEquals(VoiceProblem.OFFLINE, open.await())
    }
}
