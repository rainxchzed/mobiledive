package dev.rainxchzed.mobiledive.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import dev.rainxchzed.mobiledive.data.DebugLog

class AndroidRecognizers(private val context: Context) : RecognizerFactory {
    // Languages the on-device recognizer turned down, so later turns skip it at once.
    private val notOnDevice = mutableSetOf<String>()

    override fun create(language: String, onEvent: (RecognizerEvent) -> Unit): Recognizer =
        AndroidRecognizer(context, language, notOnDevice, onEvent)
}

private class AndroidRecognizer(
    private val context: Context,
    private val language: String,
    private val notOnDevice: MutableSet<String>,
    private val onEvent: (RecognizerEvent) -> Unit,
) : Recognizer {
    private var engine: SpeechRecognizer? = null
    private var onDevice = false

    override fun start() {
        val microphone = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
        if (microphone != PackageManager.PERMISSION_GRANTED) {
            return onEvent(RecognizerEvent.Failed(VoiceProblem.NO_PERMISSION))
        }
        val current = engine ?: create()?.also { engine = it }
            ?: return onEvent(RecognizerEvent.Failed(VoiceProblem.NO_RECOGNIZER))
        current.startListening(request())
    }

    override fun stop() {
        engine?.stopListening()
    }

    override fun close() {
        engine?.setRecognitionListener(null)
        engine?.cancel()
        engine?.destroy()
        engine = null
    }

    private fun create(): SpeechRecognizer? {
        onDevice = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && language !in notOnDevice &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        val created = when {
            onDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            SpeechRecognizer.isRecognitionAvailable(context) -> SpeechRecognizer.createSpeechRecognizer(context)
            else -> null
        }
        created?.setRecognitionListener(Listener())
        return created
    }

    private fun request() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, PATIENCE_MILLIS)
        .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, PATIENCE_MILLIS)

    private fun onError(code: Int) {
        DebugLog.write("Recognizer stopped with code $code, on device: $onDevice")
        if (onDevice && code in LANGUAGE_ERRORS) {
            notOnDevice += language
            close()
            return start()
        }
        // A busy recognizer still holds the last pass, so it gets a clean start.
        if (code == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) close()
        onEvent(
            when (code) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                SpeechRecognizer.ERROR_CLIENT,
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                ERROR_SERVER_DISCONNECTED,
                -> RecognizerEvent.Ended
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                SpeechRecognizer.ERROR_SERVER,
                -> RecognizerEvent.Failed(VoiceProblem.OFFLINE)
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> RecognizerEvent.Failed(VoiceProblem.NO_PERMISSION)
                in LANGUAGE_ERRORS -> RecognizerEvent.Failed(VoiceProblem.LANGUAGE)
                else -> RecognizerEvent.Failed(VoiceProblem.FAILED)
            },
        )
    }

    private inner class Listener : RecognitionListener {
        override fun onBeginningOfSpeech() = onEvent(RecognizerEvent.SpeechStarted)

        override fun onPartialResults(results: Bundle?) = onEvent(RecognizerEvent.Partial(results.text()))

        override fun onResults(results: Bundle?) = onEvent(RecognizerEvent.Final(results.text()))

        override fun onError(error: Int) = this@AndroidRecognizer.onError(error)

        override fun onReadyForSpeech(params: Bundle?) = Unit

        override fun onRmsChanged(rmsdB: Float) = Unit

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() = Unit

        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        private fun Bundle?.text(): String =
            this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
    }

    private companion object {
        const val PATIENCE_MILLIS = 10_000L

        // These three constants arrived in Android 12.
        const val ERROR_SERVER_DISCONNECTED = 11
        val LANGUAGE_ERRORS = setOf(12, 13)
    }
}
