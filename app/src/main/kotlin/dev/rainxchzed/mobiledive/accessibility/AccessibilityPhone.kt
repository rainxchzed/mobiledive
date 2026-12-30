package dev.rainxchzed.mobiledive.accessibility

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import dev.rainxchzed.mobiledive.agent.ActionResult
import dev.rainxchzed.mobiledive.agent.AgentAction
import dev.rainxchzed.mobiledive.agent.AppMatcher
import dev.rainxchzed.mobiledive.agent.GlobalKey
import dev.rainxchzed.mobiledive.agent.Phone
import dev.rainxchzed.mobiledive.agent.ScrollDirection
import dev.rainxchzed.mobiledive.agent.SwipeDirection
import dev.rainxchzed.mobiledive.agent.targetId
import dev.rainxchzed.mobiledive.data.InstalledApp
import dev.rainxchzed.mobiledive.data.InstalledApps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class AccessibilityPhone(
    private val connection: AccessibilityConnection,
    private val reader: ScreenReader,
    private val settler: UiSettler,
    private val gestures: Gestures,
    private val apps: InstalledApps,
) : Phone {

    override suspend fun readScreen(): ScreenSnapshot? = withContext(Dispatchers.Default) { reader.capture() }

    override suspend fun findApp(name: String): InstalledApp? =
        withContext(Dispatchers.Default) { AppMatcher.find(name, apps.launchable()) }

    override suspend fun perform(
        action: AgentAction,
        screen: ScreenSnapshot,
        preferGesture: Boolean,
    ): ActionResult = withContext(Dispatchers.Default) {
        val service = connection.service.value ?: return@withContext ActionResult.Failed("The accessibility service is off")
        val result = when (action) {
            is AgentAction.Swipe -> swipe(service, action.direction, screen)
            is AgentAction.Press -> press(service, action.key)
            is AgentAction.OpenApp -> openApp(service, action.name)
            is AgentAction.Wait -> ActionResult.Ok().also { delay(action.millis.coerceIn(0, MAX_WAIT_MILLIS)) }
            is AgentAction.AskUser, is AgentAction.Done -> ActionResult.Ok()
            else -> onElement(service, action, screen, preferGesture)
        }
        settler.await()
        result
    }

    private suspend fun onElement(
        service: AgentAccessibilityService,
        action: AgentAction,
        screen: ScreenSnapshot,
        preferGesture: Boolean,
    ): ActionResult {
        val id = action.targetId
        val node = screen.nodes[id] ?: return ActionResult.Failed("There is no element $id on the latest screen")
        if (reader.targetWindow(service)?.id != screen.windowId) return moved
        return when (action) {
            is AgentAction.Tap -> tap(service, node, preferGesture)
            is AgentAction.LongPress -> longPress(service, node)
            is AgentAction.Type -> type(node, action.text, action.submit)
            is AgentAction.Scroll -> scroll(service, scrollTarget(node, screen), action.direction)
            else -> ActionResult.Failed("Not an element action")
        }
    }

    private suspend fun tap(service: AgentAccessibilityService, node: UiNode, preferGesture: Boolean): ActionResult {
        val target = node.clickTarget() ?: node
        val fresh = refreshed(target) ?: return gone
        if (!preferGesture && fresh.info.isClickable && fresh.info.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return ActionResult.Ok()
        }
        val bounds = if (target === node) fresh.node.bounds else node.bounds
        return if (gestures.tap(service, bounds)) ActionResult.Ok() else ActionResult.Failed("The tap was cancelled")
    }

    private suspend fun longPress(service: AgentAccessibilityService, node: UiNode): ActionResult {
        val target = (sequenceOf(node) + node.ancestors()).firstOrNull { it.longClickable }
        if (target != null) {
            val fresh = refreshed(target) ?: return gone
            if (fresh.info.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) return ActionResult.Ok()
        }
        val fresh = refreshed(node) ?: return gone
        return if (gestures.longPress(service, fresh.node.bounds)) {
            ActionResult.Ok()
        } else {
            ActionResult.Failed("The long press was cancelled")
        }
    }

    private suspend fun type(node: UiNode, text: String, submit: Boolean): ActionResult {
        val info = refreshed(node.field())?.info ?: return gone
        if (info.isPassword) return ActionResult.Failed("This is a password field, so nothing was typed")
        if (!info.isEditable) return ActionResult.Failed("This element is not a text field")
        if (!info.isFocused && !info.performAction(AccessibilityNodeInfo.ACTION_FOCUS)) {
            info.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        val arguments = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        if (!info.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)) {
            return ActionResult.Failed("The field did not accept text")
        }
        return if (submit) pressEnter(info) else ActionResult.Ok()
    }

    private suspend fun pressEnter(info: AccessibilityNodeInfo): ActionResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return ActionResult.Ok("Typed, but this Android version cannot press Enter")
        }
        delay(ENTER_DELAY_MILLIS)
        return if (info.performAction(AccessibilityAction.ACTION_IME_ENTER.id)) {
            ActionResult.Ok()
        } else {
            ActionResult.Ok("Typed, but the field did not accept Enter")
        }
    }

    private suspend fun scroll(
        service: AgentAccessibilityService,
        target: UiNode,
        direction: ScrollDirection,
    ): ActionResult {
        val info = (target.handle as? AccessibilityNodeInfo)?.takeIf { it.refresh() } ?: return gone
        val action = scrollActions(direction).firstOrNull { it in info.actionList }
        if (action != null && info.performAction(action.id)) return ActionResult.Ok()
        return if (gestures.swipe(service, target.bounds, direction)) {
            ActionResult.Ok()
        } else {
            ActionResult.Failed("The swipe was cancelled")
        }
    }

    private suspend fun swipe(
        service: AgentAccessibilityService,
        direction: SwipeDirection,
        screen: ScreenSnapshot,
    ): ActionResult {
        if (reader.targetWindow(service)?.id != screen.windowId) return moved
        val bounds = screen.root?.bounds ?: return moved
        val reveals = if (direction == SwipeDirection.UP) ScrollDirection.DOWN else ScrollDirection.UP
        return if (gestures.swipe(service, bounds, reveals)) ActionResult.Ok() else ActionResult.Failed("The swipe was cancelled")
    }

    // Models often name a title or a row, and mean the list it belongs to.
    private fun scrollTarget(node: UiNode, screen: ScreenSnapshot): UiNode =
        (sequenceOf(node) + node.ancestors()).firstOrNull { it.scrollable }
            ?: screen.root?.descendants()?.firstOrNull { it.scrollable && it.visible }
            ?: node

    // Forward and backward carry no axis, so sideways scrolls without a real action use a swipe.
    private fun scrollActions(direction: ScrollDirection): List<AccessibilityAction> = when (direction) {
        ScrollDirection.DOWN -> listOf(AccessibilityAction.ACTION_SCROLL_DOWN, AccessibilityAction.ACTION_SCROLL_FORWARD)
        ScrollDirection.UP -> listOf(AccessibilityAction.ACTION_SCROLL_UP, AccessibilityAction.ACTION_SCROLL_BACKWARD)
        ScrollDirection.LEFT -> listOf(AccessibilityAction.ACTION_SCROLL_LEFT)
        ScrollDirection.RIGHT -> listOf(AccessibilityAction.ACTION_SCROLL_RIGHT)
    }

    private fun press(service: AccessibilityService, key: GlobalKey): ActionResult {
        val action = when (key) {
            GlobalKey.BACK -> AccessibilityService.GLOBAL_ACTION_BACK
            GlobalKey.HOME -> AccessibilityService.GLOBAL_ACTION_HOME
            GlobalKey.RECENTS -> AccessibilityService.GLOBAL_ACTION_RECENTS
            GlobalKey.NOTIFICATIONS -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
        }
        return if (service.performGlobalAction(action)) ActionResult.Ok() else ActionResult.Failed("The system refused")
    }

    private suspend fun openApp(service: AgentAccessibilityService, name: String): ActionResult {
        val installed = apps.launchable()
        val app = AppMatcher.find(name, installed) ?: return ActionResult.Failed(
            "No app matches \"$name\". Closest: ${AppMatcher.suggestions(name, installed).joinToString()}",
        )
        if (!apps.launch(app)) return ActionResult.Failed("${app.label} could not be opened")
        withTimeoutOrNull(APP_START_MILLIS) {
            while (reader.targetWindow(service)?.root?.packageName != app.packageName) delay(APP_POLL_MILLIS)
        }
        return ActionResult.Ok("Opened ${app.label}")
    }

    private class Fresh(val info: AccessibilityNodeInfo, val node: UiNode)

    // Lists reuse views, so an element that now reads differently counts as gone.
    private fun refreshed(node: UiNode): Fresh? {
        val info = node.handle as? AccessibilityNodeInfo ?: return null
        if (!info.refresh()) return null
        val now = NodeReader.read(info)
        return Fresh(info, now).takeIf { now.readableName() == node.readableName() }
    }

    private companion object {
        const val MAX_WAIT_MILLIS = 10_000L
        const val ENTER_DELAY_MILLIS = 150L
        const val APP_START_MILLIS = 4_000L
        const val APP_POLL_MILLIS = 100L
        val moved = ActionResult.Failed("The screen changed before the action ran, so nothing was done")
        val gone = ActionResult.Failed("That element changed or is gone, so nothing was done")
    }
}
