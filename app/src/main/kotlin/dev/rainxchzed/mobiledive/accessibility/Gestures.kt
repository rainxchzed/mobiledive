package dev.rainxchzed.mobiledive.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import dev.rainxchzed.mobiledive.agent.ScrollDirection
import dev.rainxchzed.mobiledive.agent.SwipeDirection
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

class Gestures {
    suspend fun tap(service: AgentAccessibilityService, bounds: Bounds): Boolean =
        stroke(service, pointPath(bounds), TAP_MILLIS)

    suspend fun longPress(service: AgentAccessibilityService, bounds: Bounds): Boolean =
        stroke(service, pointPath(bounds), LONG_PRESS_MILLIS)

    // Scrolling down means showing what is below, so the finger moves up.
    suspend fun swipe(service: AgentAccessibilityService, bounds: Bounds, direction: ScrollDirection): Boolean {
        val x = bounds.centerX.toFloat()
        val y = bounds.centerY.toFloat()
        val dx = bounds.width * SWIPE_REACH
        val dy = bounds.height * SWIPE_REACH
        val path = Path()
        when (direction) {
            ScrollDirection.DOWN -> path.line(x, y + dy, x, y - dy)
            ScrollDirection.UP -> path.line(x, y - dy, x, y + dy)
            ScrollDirection.RIGHT -> path.line(x + dx, y, x - dx, y)
            ScrollDirection.LEFT -> path.line(x - dx, y, x + dx, y)
        }
        return stroke(service, path, SWIPE_MILLIS)
    }

    // From the middle of an element to the edge of the screen.
    suspend fun fling(service: AgentAccessibilityService, from: Bounds, screen: Bounds, direction: SwipeDirection): Boolean {
        val margin = screen.height * EDGE_SHARE
        val end = if (direction == SwipeDirection.UP) screen.top + margin else screen.bottom - margin
        val x = from.centerX.toFloat()
        return stroke(service, Path().apply { line(x, from.centerY.toFloat(), x, end) }, SWIPE_MILLIS)
    }

    private fun Path.line(fromX: Float, fromY: Float, toX: Float, toY: Float) {
        moveTo(fromX, fromY)
        lineTo(toX, toY)
    }

    private fun pointPath(bounds: Bounds) = Path().apply {
        moveTo(bounds.centerX.toFloat(), bounds.centerY.toFloat())
        lineTo(bounds.centerX + 1f, bounds.centerY.toFloat())
    }

    private suspend fun stroke(service: AgentAccessibilityService, path: Path, millis: Long): Boolean {
        val area = RectF().also { path.computeBounds(it, true) }
        val touched = Rect().also(area::roundOut).apply { inset(-FINGER_PIXELS, -FINGER_PIXELS) }
        return service.clearOfPill(touched) { dispatch(service, path, millis) }
    }

    private suspend fun dispatch(service: AccessibilityService, path: Path, millis: Long): Boolean =
        suspendCancellableCoroutine { continuation ->
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0, millis))
                .build()
            val callback = object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(description: GestureDescription?) = finish(true)

                override fun onCancelled(description: GestureDescription?) = finish(false)

                private fun finish(done: Boolean) {
                    if (continuation.isActive) continuation.resume(done)
                }
            }
            if (!service.dispatchGesture(gesture, callback, null)) continuation.resume(false)
        }

    private companion object {
        const val FINGER_PIXELS = 4
        const val TAP_MILLIS = 60L
        const val LONG_PRESS_MILLIS = 800L
        const val SWIPE_MILLIS = 350L
        const val SWIPE_REACH = 0.3f
        const val EDGE_SHARE = 0.05f
    }
}
