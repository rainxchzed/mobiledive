package dev.rainxchzed.mobiledive.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import dev.rainxchzed.mobiledive.data.SettingsRepository
import dev.rainxchzed.mobiledive.data.VoiceSettings
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class Speaker(
    private val context: Context,
    private val scope: CoroutineScope,
    settings: SettingsRepository,
    private val timer: VoiceTimer,
) {
    private val preferences = settings.voice.stateIn(scope, SharingStarted.Eagerly, VoiceSettings())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val network = context.getSystemService(ConnectivityManager::class.java)
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(assistantAudio(AudioAttributes.CONTENT_TYPE_SPEECH))
        .build()

    private val started = CompletableDeferred<TextToSpeech?>()
    private var engine: TextToSpeech? = null
    private var installed: Map<String, Voice> = emptyMap()

    // Main thread only, like everything below that touches it.
    private val waiting = LinkedHashMap<String, CompletableDeferred<Boolean>>()
    private var nextId = 0
    private var stops = 0

    private val _speaking = MutableStateFlow(false)
    val speaking = _speaking.asStateFlow()

    // Starting the engine takes a second or so, and doing it early keeps that out of the first answer.
    fun prepare() {
        if (engine != null) return
        engine = TextToSpeech(context) { status ->
            scope.launch(Dispatchers.Main) {
                val ready = engine?.takeIf { status == TextToSpeech.SUCCESS }
                ready?.setAudioAttributes(assistantAudio(AudioAttributes.CONTENT_TYPE_SPEECH))
                ready?.setOnUtteranceProgressListener(Progress())
                installed = ready?.let(::readVoices).orEmpty()
                started.complete(ready)
            }
        }
    }

    // Queues a line and returns at once.
    fun say(text: String) {
        scope.launch(Dispatchers.Main) { speak(text) }
    }

    // Returns when the line was spoken, stopped, or could not be spoken.
    suspend fun speak(text: String) = withContext(Dispatchers.Main) {
        val line = SpokenText.plain(text).take(TextToSpeech.getMaxSpeechInputLength())
        if (line.isEmpty()) return@withContext
        val stopsBefore = stops
        prepare()
        val engine = started.await() ?: return@withContext
        if (stops != stopsBefore) return@withContext
        val chosen = preferences.value
        val voice = VoicePicker.choose(options(), chosen.locale(), isOnline(), chosen.voice)
        val spoken = utter(engine, line, voice, chosen)
        // A voice that streams from a server can fail on a weak connection, so an offline one takes over.
        if (!spoken && stops == stopsBefore && voice?.needsNetwork == true) {
            utter(engine, line, VoicePicker.choose(options(), chosen.locale(), online = false, wanted = null), chosen)
        }
    }

    // Playback ends before anything else happens. Call it on the main thread.
    fun stop() {
        engine?.stop()
        stops++
        waiting.values.toList().forEach { it.complete(true) }
        waiting.clear()
        updateFocus()
    }

    suspend fun voices(language: Locale): List<VoiceOption> = withContext(Dispatchers.Main) {
        prepare()
        started.await()
        VoicePicker.rank(options(), language, isOnline())
    }

    private suspend fun utter(engine: TextToSpeech, line: String, voice: VoiceOption?, settings: VoiceSettings): Boolean {
        val id = "line-${nextId++}"
        val done = CompletableDeferred<Boolean>()
        waiting[id] = done
        updateFocus()
        if (voice != null) installed[voice.name]?.let(engine::setVoice) else engine.setLanguage(settings.locale())
        engine.setSpeechRate(settings.rate)
        if (engine.speak(line, TextToSpeech.QUEUE_ADD, null, id) != TextToSpeech.SUCCESS) finish(id, spoken = false)
        return done.await()
    }

    private fun finish(id: String, spoken: Boolean) {
        waiting.remove(id)?.complete(spoken)
        updateFocus()
    }

    // Ducks other sound while something is being said, and lets it back up afterwards.
    private fun updateFocus() {
        val busy = waiting.isNotEmpty()
        if (busy == _speaking.value) return
        _speaking.value = busy
        if (busy) audio.requestAudioFocus(focus) else audio.abandonAudioFocusRequest(focus)
    }

    private fun options(): List<VoiceOption> =
        installed.values.map { VoiceOption(it.name, it.locale, it.quality, it.latency, it.isNetworkConnectionRequired) }

    private fun readVoices(engine: TextToSpeech): Map<String, Voice> = runCatching { engine.voices }.getOrNull().orEmpty()
        .filter { TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty() }
        .associateBy { it.name }

    private fun isOnline(): Boolean = network.getNetworkCapabilities(network.activeNetwork)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

    private inner class Progress : UtteranceProgressListener() {
        override fun onStart(id: String) = timer.spoke()

        override fun onDone(id: String) = report(id, spoken = true)

        override fun onStop(id: String, interrupted: Boolean) = report(id, spoken = true)

        @Deprecated("The engine calls the version with a code, but the class still asks for this one.")
        override fun onError(id: String) = report(id, spoken = false)

        override fun onError(id: String, errorCode: Int) = report(id, spoken = false)

        private fun report(id: String, spoken: Boolean) {
            scope.launch(Dispatchers.Main) { finish(id, spoken) }
        }
    }
}
