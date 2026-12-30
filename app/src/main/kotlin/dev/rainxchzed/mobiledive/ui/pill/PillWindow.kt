package dev.rainxchzed.mobiledive.ui.pill

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Rect
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.rainxchzed.mobiledive.ui.theme.MobilediveTheme
import dev.rainxchzed.mobiledive.voice.Conversation
import dev.rainxchzed.mobiledive.voice.ConversationState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// The pill is on the screen exactly as long as a conversation is open.
class PillWindow(service: AccessibilityService, private val conversation: Conversation) {
    private val manager = service.getSystemService(WindowManager::class.java)

    // Not immediate, because a tap on the X must be over before its window goes.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val owner = WindowOwner()
    private val pill = PillView(service)
    private var visible = false

    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT,
    ).apply {
        title = "Mobiledive pill"
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
    }

    init {
        scope.launch { conversation.state.collect(::onState) }
    }

    fun destroy() {
        if (visible) manager.removeViewImmediate(pill)
        visible = false
        scope.cancel()
        owner.destroy()
    }

    // Injected gestures land on whatever is on top, so a pill in the way lets them through.
    suspend fun <T> clearOf(area: Rect, gesture: suspend () -> T): T {
        val covered = withContext(Dispatchers.Main) { visible && pill.covers(area) }
        if (!covered) return gesture()
        try {
            setTouchable(false)
            delay(WINDOW_UPDATE_MILLIS)
            return gesture()
        } finally {
            withContext(NonCancellable) { setTouchable(true) }
        }
    }

    private fun onState(state: ConversationState) {
        pill.keepScreenOn = state.keepsScreenOn
        // The keyboard needs a window that can take focus, and that takes it away from the app below.
        params.setFlag(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, !state.typing)
        when {
            state.open && !visible -> manager.addView(pill, params)
            state.open -> manager.updateViewLayout(pill, params)
            // A plain removeView draws one more frame, and a button that is still animating crashes in it.
            visible -> manager.removeViewImmediate(pill)
        }
        visible = state.open
    }

    private suspend fun setTouchable(touchable: Boolean) = withContext(Dispatchers.Main) {
        params.setFlag(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, !touchable)
        if (visible) manager.updateViewLayout(pill, params)
    }

    private fun WindowManager.LayoutParams.setFlag(flag: Int, on: Boolean) {
        flags = if (on) flags or flag else flags and flag.inv()
    }

    private inner class PillView(context: Context) : FrameLayout(context) {
        init {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            addView(
                ComposeView(context).apply {
                    setContent {
                        val state by conversation.state.collectAsState()
                        MobilediveTheme { Pill(state, conversation) }
                    }
                },
            )
        }

        // Android first offers a wrapping window 320 dp and gives it more only when it says that is too small.
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            if (MeasureSpec.getSize(widthMeasureSpec) >= resources.displayMetrics.widthPixels) return
            setMeasuredDimension(measuredWidth or MEASURED_STATE_TOO_SMALL, measuredHeight)
        }

        override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) conversation.onTouch()
            return false
        }

        fun covers(area: Rect): Boolean {
            val corner = IntArray(2).also(::getLocationOnScreen)
            return Rect.intersects(Rect(corner[0], corner[1], corner[0] + width, corner[1] + height), area)
        }
    }

    private class WindowOwner : SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry get() = saved.savedStateRegistry

        init {
            saved.performRestore(null)
            registry.currentState = Lifecycle.State.RESUMED
        }

        fun destroy() {
            registry.currentState = Lifecycle.State.DESTROYED
        }
    }

    private companion object {
        const val WINDOW_UPDATE_MILLIS = 50L
    }
}
