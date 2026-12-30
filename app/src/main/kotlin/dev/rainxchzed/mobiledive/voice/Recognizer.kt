package dev.rainxchzed.mobiledive.voice

enum class VoiceProblem { NO_PERMISSION, NO_RECOGNIZER, LANGUAGE, OFFLINE, FAILED }

sealed interface RecognizerEvent {
    data object SpeechStarted : RecognizerEvent
    data class Partial(val text: String) : RecognizerEvent
    data class Final(val text: String) : RecognizerEvent

    // The pass ended without a result, which is what silence looks like.
    data object Ended : RecognizerEvent
    data class Failed(val problem: VoiceProblem) : RecognizerEvent
}

// One recognizer that can run several passes, one after another. Use it on the main thread.
interface Recognizer {
    fun start()

    fun stop()

    fun close()
}

fun interface RecognizerFactory {
    fun create(language: String, onEvent: (RecognizerEvent) -> Unit): Recognizer
}
