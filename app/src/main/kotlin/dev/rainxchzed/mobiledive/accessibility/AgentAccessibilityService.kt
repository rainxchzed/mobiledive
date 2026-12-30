package dev.rainxchzed.mobiledive.accessibility

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import dev.rainxchzed.mobiledive.ui.bubble.BubbleController
import dev.rainxchzed.mobiledive.ui.bubble.BubbleWindows
import org.koin.android.ext.android.inject

class AgentAccessibilityService : AccessibilityService() {
    private val connection: AccessibilityConnection by inject()
    private val controller: BubbleController by inject()
    private var bubble: BubbleWindows? = null

    override fun onServiceConnected() {
        connection.attach(this)
        bubble = BubbleWindows(this, controller)
        if (!isLocked()) showBubble()
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.packageName != packageName) connection.onUiEvent()
    }

    override fun onInterrupt() = Unit

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        bubble?.onScreenChanged()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    // Runs an injected gesture with the bubble out of its way.
    suspend fun <T> clearOfBubble(area: Rect, gesture: suspend () -> T): T =
        bubble?.clearOf(area, gesture) ?: gesture()

    private fun disconnect() {
        connection.detach(this)
        val shown = bubble ?: return
        bubble = null
        unregisterReceiver(screenReceiver)
        controller.shutDown()
        shown.destroy()
    }

    private fun showBubble() {
        controller.start()
        bubble?.show()
    }

    private fun isLocked() = getSystemService(KeyguardManager::class.java).isKeyguardLocked

    // Nothing runs or listens on a phone that is locked or asleep.
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                controller.shutDown()
                bubble?.hide()
            } else if (!isLocked()) {
                showBubble()
            }
        }
    }
}
