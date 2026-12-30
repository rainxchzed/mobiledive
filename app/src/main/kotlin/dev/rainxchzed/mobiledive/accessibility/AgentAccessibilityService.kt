package dev.rainxchzed.mobiledive.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import dev.rainxchzed.mobiledive.ui.pill.PillWindow
import dev.rainxchzed.mobiledive.voice.Conversation
import dev.rainxchzed.mobiledive.voice.NotificationSounds
import org.koin.android.ext.android.inject

class AgentAccessibilityService : AccessibilityService() {
    private val connection: AccessibilityConnection by inject()
    private val conversation: Conversation by inject()
    private val sounds: NotificationSounds by inject()
    private var pill: PillWindow? = null

    override fun onServiceConnected() {
        connection.attach(this)
        if (!conversation.state.value.open) sounds.restore()
        pill = PillWindow(this, conversation)
        ContextCompat.registerReceiver(this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.packageName == packageName) return
        connection.onUiEvent()
        if (event.eventType in TOUCH_EVENTS) connection.onTouched()
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    // Runs an injected gesture with the pill out of its way.
    suspend fun <T> clearOfPill(area: Rect, gesture: suspend () -> T): T =
        pill?.clearOf(area, gesture) ?: gesture()

    private fun disconnect() {
        connection.detach(this)
        val shown = pill ?: return
        pill = null
        unregisterReceiver(screenOff)
        conversation.end()
        shown.destroy()
    }

    // Nothing runs, listens or counts down on a phone that is asleep.
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = conversation.end()
    }

    private companion object {
        val TOUCH_EVENTS = setOf(
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED,
            AccessibilityEvent.TYPE_VIEW_SCROLLED,
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
        )
    }
}
