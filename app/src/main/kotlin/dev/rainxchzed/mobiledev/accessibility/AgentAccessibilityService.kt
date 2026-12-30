package dev.rainxchzed.mobiledev.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import org.koin.android.ext.android.inject

class AgentAccessibilityService : AccessibilityService() {
    private val connection: AccessibilityConnection by inject()

    override fun onServiceConnected() {
        connection.attach(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.packageName != packageName) connection.onUiEvent()
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        connection.detach(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        connection.detach(this)
        super.onDestroy()
    }
}
