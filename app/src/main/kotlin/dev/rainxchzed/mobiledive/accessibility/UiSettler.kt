package dev.rainxchzed.mobiledive.accessibility

import android.os.SystemClock
import kotlinx.coroutines.delay

class UiSettler(private val connection: AccessibilityConnection) {
    suspend fun await(quietMillis: Long = 300, maxMillis: Long = 3_000) {
        val start = SystemClock.uptimeMillis()
        while (true) {
            val now = SystemClock.uptimeMillis()
            val quietFor = now - maxOf(start, connection.lastUiEventAt)
            if (quietFor >= quietMillis || now - start >= maxMillis) return
            delay(POLL_MILLIS)
        }
    }

    private companion object {
        const val POLL_MILLIS = 50L
    }
}
