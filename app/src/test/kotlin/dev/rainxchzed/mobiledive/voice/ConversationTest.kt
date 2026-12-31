package dev.rainxchzed.mobiledive.voice

import dev.rainxchzed.mobiledive.accessibility.ScreenSnapshot
import dev.rainxchzed.mobiledive.agent.AgentAction
import dev.rainxchzed.mobiledive.agent.AgentOutcome
import dev.rainxchzed.mobiledive.agent.AgentRunner
import dev.rainxchzed.mobiledive.agent.FakePhone
import dev.rainxchzed.mobiledive.agent.Limit
import dev.rainxchzed.mobiledive.agent.ScriptedLlm
import dev.rainxchzed.mobiledive.agent.TaskSetup
import dev.rainxchzed.mobiledive.agent.button
import dev.rainxchzed.mobiledive.agent.chat
import dev.rainxchzed.mobiledive.agent.idOf
import dev.rainxchzed.mobiledive.agent.phoneFacts
import dev.rainxchzed.mobiledive.agent.reply
import dev.rainxchzed.mobiledive.agent.screen
import dev.rainxchzed.mobiledive.llm.LlmError
import dev.rainxchzed.mobiledive.llm.LlmResult
import dev.rainxchzed.mobiledive.safety.SafetyRules
import dev.rainxchzed.mobiledive.safety.Said
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// The real conversation, runner, loop and guard. Only the phone, the model, the mic and the voice are fakes.
@OptIn(ExperimentalCoroutinesApi::class)
class ConversationTest {
    private class FakeMic : RecognizerFactory {
        private var current: ((RecognizerEvent) -> Unit)? = null
        val isOpen get() = current != null

        override fun create(language: String, onEvent: (RecognizerEvent) -> Unit): Recognizer {
            current = onEvent
            return object : Recognizer {
                override fun start() = Unit

                override fun stop() = onEvent(RecognizerEvent.Ended)

                override fun close() {
                    if (current === onEvent) current = null
                }
            }
        }

        fun send(event: RecognizerEvent) = checkNotNull(current) { "the mic is closed" }(event)
    }

    private class FakeVoice(private val scope: CoroutineScope) : SpeechOutput {
        override val speaking = MutableStateFlow(false)
        val lines = mutableListOf<String>()
        var works = true
        private var line = CompletableDeferred<Unit>()

        override fun prepare() = Unit

        override fun say(text: String) {
            scope.launch { speak(text) }
        }

        override suspend fun speak(text: String): Boolean {
            if (!works) return false
            lines += text
            speaking.value = true
            line = CompletableDeferred()
            val timer = scope.launch {
                delay(SPEECH_MILLIS)
                line.complete(Unit)
            }
            line.await()
            timer.cancel()
            speaking.value = false
            return true
        }

        override fun stop() {
            line.complete(Unit)
            speaking.value = false
        }
    }

    private class Setting(val test: TestScope, screen: ScreenSnapshot, val llm: ScriptedLlm, maxSteps: Int, budget: Int) {
        val phone = FakePhone(mutableListOf(screen))
        val mic = FakeMic()
        val voice = FakeVoice(test.backgroundScope)
        var touchedAt = 0L
        var awake = true
        var muted = false
        val runner = AgentRunner(test.backgroundScope, phone) { TaskSetup(llm, SafetyRules(), phoneFacts, maxSteps, budget) }
        val conversation = Conversation(
            scope = CoroutineScope(test.backgroundScope.coroutineContext + SupervisorJob(test.backgroundScope.coroutineContext.job)),
            runner = runner,
            voice = voice,
            talk = TalkSession(mic),
            cue = object : HoldCue {
                override fun prepare() = Unit
                override fun hold() = Unit
                override fun play() = Unit
                override fun letGo() = Unit
            },
            phone = object : OwnerPhone {
                override fun onConversationStart() {
                    muted = true
                }

                override fun onConversationEnd() {
                    muted = false
                }

                override suspend fun language() = "en-US"
                override fun now() = test.currentTime
                override fun lastTouchAt() = touchedAt
                override fun isAwake() = awake
                override fun textOf(outcome: AgentOutcome) = (outcome as? AgentOutcome.Finished)?.summary ?: outcome.toString()
                override fun textOf(limit: Limit) = "Go on?"
            },
        )
        val state get() = conversation.state.value
        val card get() = state.card

        fun start() {
            conversation.start()
            test.runCurrent()
        }

        fun say(text: String, sure: Boolean = true) {
            mic.send(RecognizerEvent.Partial(text))
            test.runCurrent()
            mic.send(RecognizerEvent.Final(text, sure))
            pass(JOIN_MILLIS)
        }

        fun pass(millis: Long) {
            test.advanceTimeBy(millis)
            test.runCurrent()
        }
    }

    private val chatWithMom = chat("Mom", "On my way")
    private val done = reply("done", """{"summary":"Finished"}""")

    private fun tap(screen: ScreenSnapshot, label: String) = reply("tap", """{"id":"${screen.idOf(label)}"}""")

    private fun conversation(
        screen: ScreenSnapshot = chatWithMom,
        llm: ScriptedLlm = ScriptedLlm(tap(screen, "Send"), done),
        maxSteps: Int = 100,
        budget: Int = 500_000,
        test: Setting.() -> Unit,
    ) = runTest { Setting(this, screen, llm, maxSteps, budget).apply { start() }.test() }

    private fun Setting.toCountdown() {
        say("text Mom on my way")
        assertEquals("Sending \"On my way\" to Mom.", voice.lines.single())
        assertFalse(mic.isOpen)
        assertTrue(card is Card.CountingDown)
        pass(SPEECH_MILLIS)
        assertEquals(5, (card as Card.CountingDown).secondsLeft)
        assertTrue(mic.isOpen)
    }

    private fun Setting.assertNothingSent() = assertEquals(emptyList<AgentAction>(), phone.performed)

    @Test
    fun `dictate a message and say stop during the countdown`() = conversation {
        toCountdown()
        pass(4_000)
        mic.send(RecognizerEvent.Partial("stop"))
        pass(20_000)
        assertNothingSent()
        assertTrue("The owner cancelled it" in llm.requests.last().user)
        assertTrue(state.open)
    }

    @Test
    fun `dictate a message and tap cancel during the countdown`() = conversation {
        toCountdown()
        pass(4_900)
        conversation.onDecision(allowed = false)
        pass(20_000)
        assertNothingSent()
    }

    @Test
    fun `cancel works while it is still being said back`() = conversation {
        say("text Mom on my way")
        conversation.onTouch()
        conversation.onDecision(allowed = false)
        pass(20_000)
        assertNothingSent()
    }

    @Test
    fun `let a countdown finish`() = conversation {
        toCountdown()
        pass(4_999)
        assertNothingSent()
        pass(1)
        assertEquals(listOf<AgentAction>(AgentAction.Tap(chatWithMom.idOf("Send"))), phone.performed)
        assertEquals("Finished", voice.lines.last())
    }

    @Test
    fun `sending something the owner did not ask for needs a yes`() = conversation {
        say("read my last message from Mom")
        assertTrue(card is Card.Confirming)
        pass(SPEECH_MILLIS + 7_999)
        assertNothingSent()
        pass(1)
        assertNothingSent()
        assertTrue("no clear answer" in llm.requests.last().user)
    }

    @Test
    fun `a clear yes allows it`() = conversation {
        say("read my last message from Mom")
        pass(SPEECH_MILLIS + 3_000)
        say("yes")
        assertEquals(1, phone.performed.size)
    }

    @Test
    fun `an unsure yes does not`() = conversation {
        say("read my last message from Mom")
        pass(SPEECH_MILLIS)
        say("yes", sure = false)
        assertNothingSent()
    }

    @Test
    fun `an unsure request asks instead of counting down`() = conversation {
        say("text Mom on my way", sure = false)
        pass(SPEECH_MILLIS)
        assertTrue(card is Card.Confirming)
    }

    @Test
    fun `a yes from before the question was asked does not count`() = conversation {
        llm.onRequest = { if (it == 1) delay(JOIN_MILLIS + 2_000) }
        say("read my last message from Mom")
        pass(1_500)
        mic.send(RecognizerEvent.Partial("yes"))
        pass(3_000)
        mic.send(RecognizerEvent.Final("yes"))
        pass(3_000)
        assertNothingSent()
    }

    @Test
    fun `ends after a minute without speech`() = conversation {
        pass(30_000)
        mic.send(RecognizerEvent.Ended)
        pass(29_999)
        assertTrue(state.open)
        pass(1)
        assertFalse(state.open)
        assertFalse(mic.isOpen)
    }

    @Test
    fun `speech starts the minute again and work does not count as silence`() = conversation {
        llm.onRequest = { if (it == 1) delay(180_000) }
        pass(50_000)
        say("what does Mom say")
        pass(179_000)
        assertTrue(state.open)
        assertTrue(state.running)
    }

    @Test
    fun `an unanswered question ends the conversation and the task`() =
        conversation(llm = ScriptedLlm(reply("ask_user", """{"question":"Which one?"}"""), done)) {
            say("open my chat")
            pass(SPEECH_MILLIS + 59_999)
            assertTrue(state.open)
            pass(1)
            assertFalse(state.open)
            assertFalse(runner.state.value.running)
        }

    @Test
    fun `notifications are muted only while a conversation is open`() {
        conversation {
            assertTrue(muted)
            say("bye")
            assertFalse(muted)
            start()
            assertTrue(muted)
            conversation.end()
            assertFalse(muted)
            start()
            pass(60_000)
            assertFalse(muted)
        }
        conversation {
            toCountdown()
            awake = false
            pass(1_000)
            assertFalse(muted)
        }
    }

    @Test
    fun `bye ends it, even during a countdown`() = conversation {
        toCountdown()
        say("bye")
        pass(20_000)
        assertFalse(state.open)
        assertFalse(mic.isOpen)
        assertNothingSent()
    }

    @Test
    fun `nothing is sent when the screen turns off during a countdown`() {
        conversation {
            toCountdown()
            pass(3_000)
            conversation.end()
            pass(20_000)
            assertNothingSent()
            assertFalse(state.open)
        }
        // The same when the system is slow to report it.
        conversation {
            toCountdown()
            awake = false
            pass(1_000)
            assertFalse(state.open)
            pass(20_000)
            assertNothingSent()
        }
    }

    @Test
    fun `nothing is sent when the mic stops working during a countdown`() = conversation {
        toCountdown()
        mic.send(RecognizerEvent.Failed(VoiceProblem.NO_PERMISSION))
        pass(20_000)
        assertNothingSent()
    }

    @Test
    fun `asks instead of counting down when it could not be said back`() = conversation {
        voice.works = false
        say("text Mom on my way")
        assertTrue(card is Card.Confirming)
        pass(20_000)
        assertNothingSent()
    }

    @Test
    fun `another text during the countdown stops it and corrects the task`() = conversation {
        toCountdown()
        say("make it running late")
        pass(20_000)
        assertNothingSent()
        assertTrue("- make it running late" in llm.requests.last().user)
    }

    @Test
    fun `a tap silences the voice at once and opens the mic`() = conversation(llm = ScriptedLlm(done)) {
        say("what time is it")
        assertTrue(voice.speaking.value)
        assertFalse(mic.isOpen)
        conversation.onTouch()
        conversation.onTap()
        pass(0)
        assertFalse(voice.speaking.value)
        assertTrue(mic.isOpen)
        assertTrue(card is Card.Result)
    }

    @Test
    fun `holding is push to talk, and the open mic comes back afterwards`() = conversation(llm = ScriptedLlm(done)) {
        conversation.onHold()
        pass(0)
        mic.send(RecognizerEvent.Partial("open the"))
        mic.send(RecognizerEvent.Final("open the"))
        pass(5_000)
        assertTrue(llm.requests.isEmpty())
        mic.send(RecognizerEvent.Final("clock"))
        conversation.onRelease()
        pass(0)
        assertTrue("Goal: open the clock" in llm.requests.single().user)
        pass(SPEECH_MILLIS)
        assertTrue(mic.isOpen)
    }

    @Test
    fun `holding stops the countdown while the owner talks`() = conversation {
        toCountdown()
        conversation.onHold()
        pass(30_000)
        assertNothingSent()
        mic.send(RecognizerEvent.Final("no, don't"))
        conversation.onRelease()
        pass(20_000)
        assertNothingSent()
    }

    @Test
    fun `the task waits while the owner talks, takes the correction, and stops on stop`() = conversation(
        screen = screen(button("Open")),
        llm = ScriptedLlm(reply("back"), reply("back"), reply("back"), done),
    ) {
        llm.onRequest = { delay(1_000) }
        say("find the first one")
        mic.send(RecognizerEvent.Partial("no the"))
        pass(10_000)
        assertEquals(0, phone.performed.size)
        mic.send(RecognizerEvent.Final("no the other one"))
        pass(1_000)
        assertTrue("- no the other one" in llm.requests.last().user)
        say("stop")
        assertFalse(state.running)
        assertTrue(state.open)
    }

    @Test
    fun `more words after an action began correct the task and never repeat the action`() {
        val clock = reply("open_app", """{"name":"Clock"}""")
        conversation(llm = ScriptedLlm(clock, done)) {
            val opening = CompletableDeferred<Unit>()
            phone.nextScreenAfter = opening
            say("open the clock")
            assertEquals(1, phone.performed.size)
            say("and tell me the time")
            opening.complete(Unit)
            pass(1_000)
            assertEquals(listOf<AgentAction>(AgentAction.OpenApp("Clock")), phone.performed)
            assertTrue("- and tell me the time" in llm.requests.last().user)
        }
    }

    @Test
    fun `asks at the step limit and goes on after a yes`() =
        conversation(screen = screen(button("Open")), llm = ScriptedLlm(reply("back"), reply("back"), done), maxSteps = 2) {
            say("go back twice")
            assertEquals(Card.KeepGoing(Limit.Steps(2)), card)
            assertEquals(2, phone.performed.size)
            pass(SPEECH_MILLIS)
            say("yes")
            assertEquals("Finished", voice.lines.last())
        }

    @Test
    fun `silence at the step limit stops the task`() =
        conversation(screen = screen(button("Open")), llm = ScriptedLlm(reply("back")), maxSteps = 2) {
            say("go back")
            pass(SPEECH_MILLIS + 8_000)
            assertEquals(AgentOutcome.OutOfSteps(2), runner.state.value.outcome)
            assertEquals(2, phone.performed.size)
        }

    @Test
    fun `the token budget covers the whole conversation and starts over with a new one`() =
        conversation(screen = screen(button("Open")), llm = ScriptedLlm(done), budget = 200) {
            say("one")
            pass(20_000)
            say("two")
            pass(20_000)
            assertEquals(220L, state.spent.tokens)
            say("three")
            assertEquals(Card.KeepGoing(Limit.Tokens), card)
            assertEquals(2, llm.requests.size)
            pass(SPEECH_MILLIS)
            say("yes")
            assertEquals(3, llm.requests.size)
            assertEquals(400L, state.spent.budget)

            conversation.end()
            start()
            assertEquals(0L, state.spent.tokens)
            say("four")
            assertEquals(4, llm.requests.size)
        }

    @Test
    fun `paying is the owner's part, and the task goes on when they are done`() {
        val shop = screen(button("Pay"))
        conversation(shop, ScriptedLlm(tap(shop, "Pay"), done)) {
            say("order it and pay")
            pass(SPEECH_MILLIS)
            assertTrue((card as Card.Asking).handsOn)
            // Nobody talks while they pay, so touches keep it open.
            repeat(4) {
                pass(40_000)
                touchedAt = test.currentTime
            }
            assertTrue(state.open)
            say("done")
            assertNothingSent()
            assertTrue("""answered "done"""" in llm.requests.last().user)
        }
        conversation(shop, ScriptedLlm(tap(shop, "Pay"), done)) {
            say("order it and pay")
            pass(SPEECH_MILLIS + 60_000)
            assertFalse(state.open)
        }
    }

    // From here on: what went wrong in a real voice session on December 30.

    private fun judged(meaning: String) = reply("answer", """{"meaning":"$meaning"}""")

    private fun Setting.judgeRequests() = llm.requests.filter { request -> request.tools.any { it.name == "answer" } }

    private fun Setting.toQuestion() {
        say("read my last message from Mom")
        assertTrue(card is Card.Confirming)
        pass(SPEECH_MILLIS)
    }

    @Test
    fun `a yes in a whole sentence counts, and the judge sees only the question and the answer`() =
        conversation(llm = ScriptedLlm(tap(chatWithMom, "Send"), judged("yes"), done)) {
            toQuestion()
            say("yeah go ahead and send it")
            assertEquals(1, phone.performed.size)
            assertEquals(
                "The app's question: Tap \"Send\" in Chat?\nThe owner's answer: yeah go ahead and send it",
                judgeRequests().single().user,
            )
        }

    @Test
    fun `a plain yes or no is decided without the model`() {
        for (word in listOf("yes", "да", "ha")) conversation {
            toQuestion()
            say(word)
            assertEquals(word, 1, phone.performed.size)
            assertTrue(judgeRequests().isEmpty())
        }
        for (word in listOf("no", "нет", "yo'q")) conversation {
            toQuestion()
            say(word)
            assertNothingSent()
            assertTrue(judgeRequests().isEmpty())
            assertTrue("The owner said no" in llm.requests.last().user)
        }
    }

    @Test
    fun `an answer that isn't a yes does nothing, reaches the model, and is asked about once more at most`() {
        for (meaning in listOf("unclear", "no")) {
            val send = chatWithMom.idOf("Send")
            fun ask(question: String) = reply("tap", """{"id":"$send","confirm_question":"$question"}""")
            val again = listOf(ask("Send it to Mom?"), ask("Send your message now?"))
            val llm = if (meaning == "no") ScriptedLlm(ask("Send it?"), judged("no"), *again.toTypedArray(), done)
            else ScriptedLlm(ask("Send it?"), judged("unclear"), again[0], judged("unclear"), again[1], done)
            conversation(llm = llm) {
                toQuestion()
                say("well maybe the other one")
                assertTrue("(\"well maybe the other one\")" in llm.requests[2].user)
                assertFalse("Corrections from the owner" in llm.requests[2].user)
                pass(SPEECH_MILLIS)
                if (meaning == "unclear") say("I don't know")
                pass(20_000)
                assertNothingSent()
                assertEquals(if (meaning == "no") 1 else 2, runner.state.value.prompts)
                assertEquals("Finished", voice.lines.last())
            }
        }
    }

    @Test
    fun `a no while the judge is still thinking wins`() =
        conversation(llm = ScriptedLlm(tap(chatWithMom, "Send"), judged("yes"), done)) {
            llm.onRequest = { if (it == 2) delay(3_000) }
            toQuestion()
            say("yeah go ahead and send it")
            assertEquals("yeah go ahead and send it", state.hearing)
            say("no")
            pass(20_000)
            assertNothingSent()
        }

    @Test
    fun `more words while the judge is thinking are judged together`() =
        conversation(llm = ScriptedLlm(tap(chatWithMom, "Send"), judged("unclear"), done)) {
            // The first verdict never comes, because the answer went on.
            llm.onRequest = { if (it == 2) delay(3_000) }
            toQuestion()
            say("yeah send it")
            say("but only tomorrow")
            pass(20_000)
            assertNothingSent()
            assertTrue(judgeRequests().last().user.endsWith("yeah send it but only tomorrow"))
        }

    @Test
    fun `an unsure or early answer is not even judged`() = conversation {
        toQuestion()
        say("yeah go ahead and send it", sure = false)
        assertNothingSent()
        assertTrue(judgeRequests().isEmpty())
    }

    @Test
    fun `starting to answer just before the limit keeps the question open`() = conversation {
        toQuestion()
        pass(7_900)
        mic.send(RecognizerEvent.SpeechStarted)
        pass(1_400)
        assertTrue(card is Card.Confirming)
        say("yes")
        assertEquals(1, phone.performed.size)
    }

    @Test
    fun `a goodbye in any words ends the conversation`() {
        val goodbye = "it is bye to you bye see you later"
        val end = reply("end_conversation")
        conversation(llm = ScriptedLlm(end)) {
            say(goodbye)
            assertFalse(state.open)
            assertFalse(muted)
        }
        conversation(screen = screen(button("Open")), llm = ScriptedLlm(reply("back"), end)) {
            llm.onRequest = { delay(1_000) }
            say("find the first one")
            pass(700)
            say(goodbye)
            pass(5_000)
            assertFalse(state.open)
        }
        conversation(llm = ScriptedLlm(tap(chatWithMom, "Send"), judged("unclear"), end)) {
            toQuestion()
            say(goodbye)
            assertFalse(state.open)
            assertNothingSent()
        }
    }

    @Test
    fun `a pause does not split a sentence, and its words stay visible`() = conversation(llm = ScriptedLlm(done)) {
        mic.send(RecognizerEvent.Partial("open the camera"))
        mic.send(RecognizerEvent.Final("open the camera"))
        pass(600)
        assertEquals("open the camera", state.hearing)
        assertFalse(state.running)
        say("and take a picture")
        assertTrue("Goal: open the camera and take a picture\n" in llm.requests.last().user)
    }

    private val opens = arrayOf(reply("back"), done)

    @Test
    fun `asks the model while it waits for more words, and does nothing before the wait is over`() =
        conversation(screen = screen(button("Open")), llm = ScriptedLlm(*opens)) {
            llm.onRequest = { delay(700) }
            mic.send(RecognizerEvent.Final("open Telegram"))
            pass(790)
            assertEquals(1, llm.requests.size)
            assertTrue(phone.performed.isEmpty())
            assertFalse(state.running)
            pass(20)
            assertEquals(1, phone.performed.size)
            pass(700)
            assertEquals(2, llm.requests.size)
            assertEquals(220, state.spent.tokens)
        }

    @Test
    fun `more words or another screen make the early answer worthless, and it is still counted`() {
        conversation(screen = screen(button("Open")), llm = ScriptedLlm(opens[0], done)) {
            mic.send(RecognizerEvent.Final("open Telegram"))
            pass(500)
            mic.send(RecognizerEvent.Final("no, open the clock"))
            pass(JOIN_MILLIS)
            assertTrue("Goal: open Telegram no, open the clock\n" in llm.requests.last().user)
            assertTrue(phone.performed.isEmpty())
            assertEquals(220, state.spent.tokens)
        }
        conversation(screen = screen(button("Open")), llm = ScriptedLlm(opens[0], done)) {
            mic.send(RecognizerEvent.Final("open Telegram"))
            pass(500)
            phone.show(screen(button("Other")))
            pass(JOIN_MILLIS)
            assertTrue("Other" in llm.requests.last().user)
            assertTrue(phone.performed.isEmpty())
        }
    }

    @Test
    fun `nothing is asked early for a goodbye, a stop, an answer or a covered screen`() {
        for (words in listOf("stop", "thanks bye")) {
            conversation(llm = ScriptedLlm(done)) {
                mic.send(RecognizerEvent.Final(words))
                pass(500)
                assertEquals(words, state.hearing)
                assertTrue(llm.requests.isEmpty())
            }
        }
        conversation(llm = ScriptedLlm(done)) {
            phone.covers = 1
            mic.send(RecognizerEvent.Final("open the camera"))
            pass(500)
            assertTrue(llm.requests.isEmpty())
            assertTrue(phone.performed.isEmpty())
        }
        conversation(llm = ScriptedLlm(reply("ask_user", """{"question":"Which one?"}"""), done)) {
            say("open the camera")
            pass(SPEECH_MILLIS)
            mic.send(RecognizerEvent.Final("the first one"))
            pass(500)
            assertEquals(1, llm.requests.size)
        }
    }

    @Test
    fun `text from a blocked app never reaches the early question`() =
        conversation(screen = screen(button("Balance 1,250"), packageName = phoneFacts.ownPackage), llm = ScriptedLlm(done)) {
            mic.send(RecognizerEvent.Final("what does it say"))
            pass(500)
            assertFalse("Balance" in llm.requests.single().user)
        }

    @Test
    fun `an early question that nobody needs any more is cancelled`() =
        conversation(screen = screen(button("Open")), llm = ScriptedLlm(done)) {
            val finished = mutableListOf<Int>()
            llm.onRequest = {
                delay(3_000)
                finished += it
            }
            mic.send(RecognizerEvent.Final("open Telegram"))
            pass(500)
            mic.send(RecognizerEvent.Final("and find my dad"))
            pass(500)
            phone.show(screen(button("Other")))
            pass(5_000)
            assertEquals(listOf(3), finished)
        }

    @Test
    fun `an early question ends with a task that was stopped before it began`() = conversation(llm = ScriptedLlm(done)) {
        val finished = mutableListOf<Int>()
        llm.onRequest = {
            delay(3_000)
            finished += it
        }
        mic.send(RecognizerEvent.Final("open Telegram"))
        pass(500)
        runner.start(Said("open Telegram", sure = true))
        runner.stop()
        pass(5_000)
        assertFalse(1 in finished)
    }

    @Test
    fun `an early failure from before the task began does not end it`() =
        conversation(llm = ScriptedLlm(LlmResult.Failure(LlmError.Offline), done)) {
            say("open Telegram")
            assertEquals(2, llm.requests.size)
            assertEquals(AgentOutcome.Finished("Finished"), runner.state.value.outcome)
        }

    @Test
    fun `nothing is asked early close to the token budget`() = conversation(llm = ScriptedLlm(done), budget = 120) {
        say("open the camera")
        pass(SPEECH_MILLIS)
        mic.send(RecognizerEvent.Final("take a picture"))
        pass(500)
        assertEquals(1, llm.requests.size)
    }

    @Test
    fun `ending the conversation ends the early question too`() = conversation(llm = ScriptedLlm(done)) {
        var finished = false
        llm.onRequest = {
            delay(3_000)
            finished = true
        }
        mic.send(RecognizerEvent.Final("open the camera"))
        pass(500)
        assertEquals(1, llm.requests.size)
        conversation.end()
        pass(5_000)
        assertFalse(finished)
    }

    @Test
    fun `a longer pause still makes one request while nothing was done`() =
        conversation(screen = screen(button("Open")), llm = ScriptedLlm(reply("back"), reply("back"), done)) {
            llm.onRequest = { delay(3_000) }
            say("open Telegram")
            pass(2_000)
            say("and find the chat with my dad")
            pass(4_000)
            assertEquals(1, phone.performed.size)
            assertTrue("Goal: open Telegram and find the chat with my dad\n" in llm.requests.last().user)
            assertFalse("Corrections" in llm.requests.last().user)
        }

    private companion object {
        const val SPEECH_MILLIS = 1_000L

        // How long the app waits for the rest of a sentence.
        const val JOIN_MILLIS = 800L
    }
}
