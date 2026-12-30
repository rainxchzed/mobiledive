package dev.rainxchzed.mobiledive.accessibility

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class AccessibilityConnection {
    private val _service = MutableStateFlow<AgentAccessibilityService?>(null)
    val service = _service.asStateFlow()

    @Volatile
    var lastUiEventAt: Long = 0
        private set

    // When something was typed, scrolled or opened. While the agent waits, only the owner does that.
    @Volatile
    var lastTouchAt: Long = 0
        private set

    fun attach(service: AgentAccessibilityService) {
        _service.value = service
    }

    fun detach(service: AgentAccessibilityService) {
        _service.compareAndSet(service, null)
    }

    fun onUiEvent() {
        lastUiEventAt = SystemClock.uptimeMillis()
    }

    fun onTouched() {
        lastTouchAt = SystemClock.uptimeMillis()
    }
}
