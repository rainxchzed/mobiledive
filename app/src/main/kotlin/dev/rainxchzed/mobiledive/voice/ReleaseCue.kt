package dev.rainxchzed.mobiledive.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

// The sound is made up front and kept ready, so nothing has to load when the owner lets go.
class ReleaseCue(context: Context, private val timer: VoiceTimer) : HoldCue {
    private val vibrator = context.getSystemService(Vibrator::class.java)
    private val marks = HandlerThread("release-cue").apply { start() }
    private val sound by lazy { createTrack(blip()).apply { reportStart() } }
    private val silence by lazy { createTrack(ShortArray(NOTE_SAMPLES)).apply { setLoopPoints(0, NOTE_SAMPLES, FOREVER) } }

    override fun prepare() {
        sound
        silence
    }

    // An idle audio output needs hundreds of milliseconds to wake up, so silence keeps it awake during the hold.
    override fun hold() = silence.play()

    override fun play() {
        timer.released()
        sound.stop()
        sound.reloadStaticData()
        sound.play()
        vibrate()
        letGo()
    }

    override fun letGo() = silence.pause()

    private fun vibrate() {
        val effect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
        } else {
            VibrationEffect.createOneShot(VIBRATION_MILLIS, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ACCESSIBILITY))
        } else {
            val audio = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY).build()
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, audio)
        }
    }

    private fun createTrack(samples: ShortArray): AudioTrack {
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        return AudioTrack.Builder()
            .setAudioAttributes(assistantAudio(AudioAttributes.CONTENT_TYPE_SONIFICATION))
            .setAudioFormat(format)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .setBufferSizeInBytes(samples.size * Short.SIZE_BYTES)
            .build()
            .apply { write(samples, 0, samples.size) }
    }

    private fun AudioTrack.reportStart() {
        notificationMarkerPosition = 1
        val listener = object : AudioTrack.OnPlaybackPositionUpdateListener {
            override fun onMarkerReached(track: AudioTrack) = timer.sounded()

            override fun onPeriodicNotification(track: AudioTrack) = Unit
        }
        setPlaybackPositionUpdateListener(listener, Handler(marks.looper))
    }

    // Two short rising notes with soft edges.
    private fun blip() = ShortArray(2 * NOTE_SAMPLES) { index ->
        val pitch = if (index < NOTE_SAMPLES) 740.0 else 1_108.0
        val inNote = index % NOTE_SAMPLES
        val edge = min(1.0, min(inNote, NOTE_SAMPLES - inNote) / (NOTE_SAMPLES * 0.2))
        (sin(2 * PI * pitch * index / SAMPLE_RATE) * edge * 0.3 * Short.MAX_VALUE).toInt().toShort()
    }

    private companion object {
        const val SAMPLE_RATE = 48_000
        const val NOTE_SAMPLES = SAMPLE_RATE * 55 / 1_000
        const val VIBRATION_MILLIS = 20L
        const val FOREVER = -1
    }
}

fun assistantAudio(contentType: Int): AudioAttributes = AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_ASSISTANT)
    .setContentType(contentType)
    .build()
