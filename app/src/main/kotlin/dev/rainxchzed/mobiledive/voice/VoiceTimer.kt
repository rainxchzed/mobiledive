package dev.rainxchzed.mobiledive.voice

import android.os.SystemClock
import dev.rainxchzed.mobiledive.data.DebugLog

// Logs how long the owner waits after letting go of the mic. DebugLog drops this in release builds.
class VoiceTimer {
    private var turn = 0
    private var releasedAt = 0L
    private var waitingForSound = false
    private var waitingForWord = false

    @Synchronized
    fun released() {
        turn++
        releasedAt = SystemClock.elapsedRealtime()
        waitingForSound = true
        waitingForWord = true
    }

    @Synchronized
    fun sounded() {
        if (waitingForSound) log("sound")
        waitingForSound = false
    }

    @Synchronized
    fun spoke() {
        if (waitingForWord) log("first spoken word")
        waitingForWord = false
    }

    private fun log(what: String) {
        DebugLog.write("Timing, voice turn $turn: release to $what ${SystemClock.elapsedRealtime() - releasedAt} ms")
    }
}
