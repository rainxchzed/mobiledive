package dev.rainxchzed.mobiledive.ui.bubble

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Rect
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.rainxchzed.mobiledive.ui.theme.MobilediveTheme
import kotlin.math.hypot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Two windows: the mic keeps its size, so a held finger never loses it when the card next to it changes.
class BubbleWindows(private val service: AccessibilityService, private val controller: BubbleController) {
    private val manager = service.getSystemService(WindowManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val owner = WindowOwner()
    private val density = service.resources.displayMetrics.density

    private val mic = MicView(service).apply { show { BubbleMic(it) } }
    private val card = CardView(service).apply { show { BubbleCardView(it, controller) } }
    private val micParams = params()
    private val cardParams = params()

    private var onRight = true
    private var atBottom = true
    private var edgeOffset = (START_OFFSET_DP * density).toInt()
    private var visible = false

    fun show() {
        if (visible) return
        visible = true
        place()
        card.isVisible = false
        manager.addView(card, cardParams)
        manager.addView(mic, micParams)
        scope.launch { controller.state.collect(::onState) }
    }

    fun hide() {
        if (!visible) return
        visible = false
        scope.coroutineContext.cancelChildren()
        manager.removeView(mic)
        manager.removeView(card)
    }

    fun destroy() {
        hide()
        scope.cancel()
        owner.destroy()
    }

    fun onScreenChanged() {
        if (!visible) return
        edgeOffset = edgeOffset.coerceIn(0, maxOffset())
        refresh()
    }

    // Injected gestures land on whatever is on top, so a bubble in the way lets them through.
    suspend fun <T> clearOf(area: Rect, gesture: suspend () -> T): T {
        val covered = withContext(Dispatchers.Main) {
            listOf(mic to micParams, card to cardParams).filter { (view, _) -> visible && view.isVisible && view.covers(area) }
        }
        if (covered.isEmpty()) return gesture()
        try {
            setTouchable(covered, false)
            delay(WINDOW_UPDATE_MILLIS)
            return gesture()
        } finally {
            withContext(NonCancellable) { setTouchable(covered, true) }
        }
    }

    private suspend fun setTouchable(windows: List<Pair<View, WindowManager.LayoutParams>>, touchable: Boolean) =
        withContext(Dispatchers.Main) {
            windows.forEach { (_, params) -> params.setFlag(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, !touchable) }
            refresh()
        }

    private fun View.covers(area: Rect): Boolean {
        val corner = IntArray(2).also(::getLocationOnScreen)
        return Rect.intersects(Rect(corner[0], corner[1], corner[0] + width, corner[1] + height), area)
    }

    private fun onState(state: BubbleState) {
        card.isVisible = state.card != null
        mic.keepScreenOn = state.keepsScreenOn
        // The keyboard needs a window that can take focus, and that takes it away from the app below.
        cardParams.setFlag(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, !state.typing)
        refresh()
    }

    private fun WindowManager.LayoutParams.setFlag(flag: Int, on: Boolean) {
        flags = if (on) flags or flag else flags and flag.inv()
    }

    private fun refresh() {
        if (!visible) return
        place()
        manager.updateViewLayout(mic, micParams)
        manager.updateViewLayout(card, cardParams)
    }

    // Both windows hang on the same corner of the screen, so the card grows towards the middle.
    private fun place() {
        val corner = (if (onRight) Gravity.RIGHT else Gravity.LEFT) or (if (atBottom) Gravity.BOTTOM else Gravity.TOP)
        micParams.gravity = corner
        micParams.x = 0
        micParams.y = edgeOffset
        cardParams.gravity = corner
        cardParams.x = (MIC_WINDOW_DP * density).toInt()
        cardParams.y = edgeOffset
    }

    private fun maxOffset(): Int {
        val frame = Rect().also(mic::getWindowVisibleDisplayFrame)
        return (frame.height() - mic.height).coerceAtLeast(0)
    }

    private fun params() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT,
    ).apply { title = "Mobiledive bubble" }

    private open inner class BubbleView(context: Context) : FrameLayout(context) {
        fun show(content: @Composable (BubbleState) -> Unit) {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            addView(
                ComposeView(context).apply {
                    setContent {
                        val state by controller.state.collectAsState()
                        MobilediveTheme { content(state) }
                    }
                },
            )
        }
    }

    private inner class CardView(context: Context) : BubbleView(context) {
        override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) controller.onTouch()
            return false
        }
    }

    private inner class MicView(context: Context) : BubbleView(context) {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var silenced = false
        private var holding = false
        private var dragging = false
        private val hold = Runnable {
            holding = true
            controller.onMicHold()
        }

        override fun onInterceptTouchEvent(event: MotionEvent) = true

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    silenced = controller.onTouch()
                    holding = false
                    dragging = false
                    downX = event.rawX
                    downY = event.rawY
                    postDelayed(hold, HOLD_MILLIS)
                }
                MotionEvent.ACTION_MOVE -> onMove(event)
                MotionEvent.ACTION_UP -> {
                    removeCallbacks(hold)
                    when {
                        holding -> controller.onMicRelease()
                        dragging -> settle()
                        else -> performClick()
                    }
                }
                // An injected gesture can cancel a real touch, and what was said until then still counts.
                MotionEvent.ACTION_CANCEL -> {
                    removeCallbacks(hold)
                    if (holding) controller.onMicRelease() else if (dragging) settle()
                }
            }
            return true
        }

        override fun performClick(): Boolean {
            super.performClick()
            if (!silenced) controller.onMicTap()
            return true
        }

        private fun onMove(event: MotionEvent) {
            val moved = hypot(event.rawX - downX, event.rawY - downY)
            val early = event.eventTime - event.downTime < DRAG_DECISION_MILLIS
            if (!dragging && ((!holding && moved > slop) || (holding && early && moved > slop * 2))) {
                removeCallbacks(hold)
                if (holding) controller.onMicHoldCancelled()
                holding = false
                dragging = true
                startX = micParams.x
                startY = micParams.y
            }
            if (!dragging) return
            val dx = (event.rawX - downX).toInt()
            val dy = (event.rawY - downY).toInt()
            micParams.x = startX + if (onRight) -dx else dx
            micParams.y = startY + if (atBottom) -dy else dy
            manager.updateViewLayout(this, micParams)
        }

        // Snaps to the nearest side. The nearest corner also decides which way the card grows.
        private fun settle() {
            dragging = false
            val frame = Rect().also(::getWindowVisibleDisplayFrame)
            val corner = IntArray(2).also(::getLocationOnScreen)
            val centerX = corner[0] + width / 2
            val centerY = corner[1] + height / 2
            onRight = centerX > frame.centerX()
            atBottom = centerY > frame.centerY()
            val distance = if (atBottom) frame.bottom - corner[1] - height else corner[1] - frame.top
            edgeOffset = distance.coerceIn(0, maxOffset())
            val fromEdge = if (onRight) frame.right - corner[0] - width else corner[0] - frame.left
            place()
            ValueAnimator.ofInt(fromEdge.coerceAtLeast(0), 0).setDuration(SNAP_MILLIS).apply {
                addUpdateListener {
                    micParams.x = it.animatedValue as Int
                    if (visible) manager.updateViewLayout(this@MicView, micParams)
                }
            }.start()
            manager.updateViewLayout(card, cardParams)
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
        const val START_OFFSET_DP = 160
        const val HOLD_MILLIS = 150L
        const val DRAG_DECISION_MILLIS = 450L
        const val SNAP_MILLIS = 180L
        const val WINDOW_UPDATE_MILLIS = 50L
    }
}
