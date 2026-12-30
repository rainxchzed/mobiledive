package dev.rainxchzed.mobiledive.voice

import android.content.Context
import android.media.AudioManager
import androidx.core.content.edit
import dev.rainxchzed.mobiledive.data.DebugLog

// Some recognizers make a sound whenever they start or stop, and an open mic restarts them every few seconds.
class NotificationSounds(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val saved = context.getSharedPreferences("notification_sounds", Context.MODE_PRIVATE)

    fun mute() {
        if (audio.isStreamMute(AudioManager.STREAM_NOTIFICATION)) return
        val rings = !audio.isStreamMute(AudioManager.STREAM_RING)
        // Saved first, so that a crash or a force stop can't leave the phone silent for good.
        saved.edit(commit = true) { putBoolean(MUTED, true) }
        if (!adjust(AudioManager.ADJUST_MUTE)) return forget()
        // On many phones the ringtone shares this volume, and a missed call is worse than a beep.
        if (rings && audio.isStreamMute(AudioManager.STREAM_RING)) restore()
    }

    // Leaves the sounds alone when the owner had muted them before the conversation, and tries again later when it is refused.
    fun restore() {
        if (saved.getBoolean(MUTED, false) && adjust(AudioManager.ADJUST_UNMUTE)) forget()
    }

    private fun forget() = saved.edit(commit = true) { remove(MUTED) }

    // Do Not Disturb can forbid the change.
    private fun adjust(direction: Int): Boolean = try {
        audio.adjustStreamVolume(AudioManager.STREAM_NOTIFICATION, direction, 0)
        true
    } catch (refused: SecurityException) {
        DebugLog.write("Notification sounds: ${refused.message}")
        false
    }

    private companion object {
        const val MUTED = "muted"
    }
}
