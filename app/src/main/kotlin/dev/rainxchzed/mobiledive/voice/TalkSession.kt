package dev.rainxchzed.mobiledive.voice

import kotlinx.coroutines.Deferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

sealed interface Hearing {
    data class Heard(val text: String) : Hearing {
        var sure = true
            private set

        constructor(text: String, sure: Boolean) : this(text) {
            this.sure = sure
        }
    }

    data object Nothing : Hearing
    data class Failed(val problem: VoiceProblem) : Hearing
}

// What an open mic reports while a conversation goes on.
sealed interface Talk {
    data class Hearing(val text: String) : Talk
    data class Said(val text: String, val sure: Boolean = true) : Talk
    data object Silence : Talk
}

class TalkSession(private val recognizers: RecognizerFactory) {

    // Only the release ends the turn. When the recognizer gives up on a pause, it starts again and the text is appended.
    suspend fun listen(language: String, released: Deferred<Unit>, onText: (String) -> Unit): Hearing {
        val events = Channel<RecognizerEvent>(Channel.UNLIMITED)
        val recognizer = recognizers.create(language) { events.trySend(it) }
        val transcript = Transcript()
        var silentPasses = 0
        try {
            recognizer.start()
            while (true) {
                val event = select<RecognizerEvent?> {
                    released.onAwait { null }
                    events.onReceive { it }
                } ?: break
                if (event is RecognizerEvent.Failed) return Hearing.Failed(event.problem)
                transcript.add(event)
                onText(transcript.text)
                if (event !is RecognizerEvent.Final && event !is RecognizerEvent.Ended) continue
                silentPasses = if (event is RecognizerEvent.Ended) silentPasses + 1 else 0
                if (silentPasses == MAX_SILENT_PASSES) return Hearing.Failed(VoiceProblem.FAILED)
                if (event is RecognizerEvent.Ended) withTimeoutOrNull(RESTART_MILLIS) { released.await() }
                recognizer.start()
            }
            if (transcript.isWaiting) {
                recognizer.stop()
                withTimeoutOrNull(LAST_WORDS_MILLIS) {
                    while (transcript.isWaiting) {
                        transcript.add(events.receive())
                        onText(transcript.text)
                    }
                }
            }
        } finally {
            recognizer.close()
        }
        return transcript.text.let { if (it.isEmpty()) Hearing.Nothing else Hearing.Heard(it, transcript.sure) }
    }

    // Listens once, without a held button, and gives up after the time is over.
    suspend fun listenFor(language: String, millis: Long): Hearing {
        val events = Channel<RecognizerEvent>(Channel.UNLIMITED)
        val recognizer = recognizers.create(language) { events.trySend(it) }
        try {
            recognizer.start()
            val heard = withTimeoutOrNull(millis) {
                var result: Hearing? = null
                while (result == null) {
                    when (val event = events.receive()) {
                        is RecognizerEvent.Final -> if (event.text.isBlank()) recognizer.start() else result = Hearing.Heard(event.text, event.sure)
                        is RecognizerEvent.Failed -> result = Hearing.Failed(event.problem)
                        RecognizerEvent.Ended -> {
                            delay(RESTART_MILLIS)
                            recognizer.start()
                        }
                        else -> Unit
                    }
                }
                result
            }
            return heard ?: Hearing.Nothing
        } finally {
            recognizer.close()
        }
    }

    // Keeps the mic open until it is cancelled, and returns only when the phone can't listen.
    suspend fun converse(language: String, onTalk: (Talk) -> Unit): VoiceProblem {
        val events = Channel<RecognizerEvent>(Channel.UNLIMITED)
        val recognizer = recognizers.create(language) { events.trySend(it) }
        var partial = ""
        var failures = 0
        fun finish(text: String, sure: Boolean) {
            partial = ""
            onTalk(if (text.isBlank()) Talk.Silence else Talk.Said(text.trim(), sure))
        }
        try {
            recognizer.startPhrase()
            while (true) {
                when (val event = events.receive()) {
                    RecognizerEvent.SpeechStarted -> continue
                    is RecognizerEvent.Partial -> {
                        if (event.text.isBlank()) continue
                        partial = event.text
                        failures = 0
                        onTalk(Talk.Hearing(partial))
                        continue
                    }
                    is RecognizerEvent.Final -> finish(event.text.ifBlank { partial }, sure = event.sure && event.text.isNotBlank())
                    RecognizerEvent.Ended -> {
                        finish(partial, sure = false)
                        delay(RESTART_MILLIS)
                    }
                    is RecognizerEvent.Failed -> {
                        finish(partial, sure = false)
                        val passing = event.problem == VoiceProblem.OFFLINE || event.problem == VoiceProblem.FAILED
                        if (!passing || ++failures == MAX_FAILURES) return event.problem
                        delay(RETRY_MILLIS)
                    }
                }
                recognizer.startPhrase()
            }
        } finally {
            recognizer.close()
        }
    }

    private companion object {
        const val RESTART_MILLIS = 120L
        const val LAST_WORDS_MILLIS = 2_000L
        const val MAX_SILENT_PASSES = 20
        const val MAX_FAILURES = 3
        const val RETRY_MILLIS = 1_000L
    }
}

// Text from finished passes, plus what the current pass has so far.
class Transcript {
    private val finished = mutableListOf<String>()
    private var current = ""

    // False when any part is a guess or never got its final result.
    var sure = true
        private set
        get() = field && current.isBlank()

    // True until the current pass has said its last word.
    var isWaiting = true
        private set

    val text: String get() = (finished + current).filter { it.isNotBlank() }.joinToString(" ") { it.trim() }

    fun add(event: RecognizerEvent) {
        when (event) {
            RecognizerEvent.SpeechStarted -> isWaiting = true
            is RecognizerEvent.Partial -> {
                isWaiting = true
                // Some recognizers send an empty partial at the end, and that must not erase what was heard.
                if (event.text.isNotBlank()) current = event.text
            }
            is RecognizerEvent.Final -> finish(event.text.ifBlank { current }, event.sure && event.text.isNotBlank())
            RecognizerEvent.Ended, is RecognizerEvent.Failed -> finish(current, sure = current.isBlank())
        }
    }

    private fun finish(text: String, sure: Boolean) {
        finished += text
        this.sure = sure && this.sure
        current = ""
        isWaiting = false
    }
}
