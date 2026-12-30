package dev.rainxchzed.mobiledive.accessibility

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.accessibility.AccessibilityWindowInfo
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

    // The recent apps or a dialog that an action opened, as long as it stays in front.
    @Volatile
    private var opened: Int? = null

    override suspend fun isCovered(): Boolean = withContext(Dispatchers.Default) {
        val service = connection.service.value ?: return@withContext false
        val window = reader.targetWindow(service) ?: return@withContext false
        window.isSystemPanel() || window.id == opened
    }

    override suspend fun perform(
        action: AgentAction,
        screen: ScreenSnapshot,
        preferGesture: Boolean,
    ): ActionResult = withContext(Dispatchers.Default) {
        val service = connection.service.value ?: return@withContext ActionResult.Failed("The accessibility service is off")
        val result = when (action) {
            is AgentAction.Swipe -> swipe(service, action, screen)
            is AgentAction.Press -> press(service, action.key)
            is AgentAction.OpenApp -> openApp(service, action.name)
            is AgentAction.Wait -> waitFor(screen, action.millis.coerceIn(0, MAX_WAIT_MILLIS))
            is AgentAction.AskUser, is AgentAction.Done, AgentAction.EndConversation -> ActionResult.Ok()
            else -> onElement(service, action, screen, preferGesture)
        }
        if (result is ActionResult.Ok) awaitEffect(action, screen)
        settler.await()
        remember(service, action)
        result
    }

    // The screen can take a moment to react, and reading it too early looks as if nothing happened.
    private suspend fun awaitEffect(action: AgentAction, screen: ScreenSnapshot) {
        val limit = when (action) {
            is AgentAction.Press -> KEY_EFFECT_MILLIS
            is AgentAction.Tap, is AgentAction.LongPress, is AgentAction.Swipe, is AgentAction.Scroll -> EFFECT_MILLIS
            is AgentAction.Type -> if (action.submit) EFFECT_MILLIS else return
            else -> return
        }
        withTimeoutOrNull(limit) { while (reader.capture()?.text == screen.text) delay(POLL_MILLIS) }
    }

    // Ends as soon as something new shows up. Clocks and progress numbers don't count.
    private suspend fun waitFor(screen: ScreenSnapshot, millis: Long): ActionResult {
        fun String.withoutNumbers() = filterNot(Char::isDigit)
        val before = screen.text.withoutNumbers()
        val changed = withTimeoutOrNull(millis) {
            while (reader.capture()?.text?.withoutNumbers() == before) delay(POLL_MILLIS)
        }
        return ActionResult.Ok(if (changed != null) "the screen changed" else "nothing changed in that time")
    }

    private fun remember(service: AgentAccessibilityService, action: AgentAction) {
        val window = reader.targetWindow(service)
        opened = when {
            window == null -> null
            action == AgentAction.Press(GlobalKey.RECENTS) -> window.id
            action !is AgentAction.Press && window.id == opened -> opened
            isDialog(service, window) -> window.id
            else -> null
        }
    }

    // A dialog is the only app window there is, and it doesn't fill the screen.
    private fun isDialog(service: AgentAccessibilityService, window: AccessibilityWindowInfo): Boolean {
        if (service.windows.count { it.type == AccessibilityWindowInfo.TYPE_APPLICATION } != 1) return false
        val area = Rect().also(window::getBoundsInScreen)
        val display = service.resources.displayMetrics
        return area.width() < display.widthPixels * FULL_SHARE || area.height() < display.heightPixels * FULL_SHARE
    }

    // The notification shade, quick settings, or another panel of the system in front of the app.
    private fun AccessibilityWindowInfo.isSystemPanel(): Boolean =
        type == AccessibilityWindowInfo.TYPE_SYSTEM && root?.packageName == SYSTEM_UI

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
        val action = scrollActions(direction, info.isSideways()).firstOrNull { it in info.actionList }
        if (action != null && info.performAction(action.id)) return ActionResult.Ok()
        // A finger moving sideways can delete a mail or start a call.
        if (direction == ScrollDirection.LEFT || direction == ScrollDirection.RIGHT) {
            return ActionResult.Failed("This can't be scrolled sideways, or not any further, so nothing was done")
        }
        // On a small button, a swipe that stays inside it is a press.
        if (!target.scrollable) return ActionResult.Failed("Nothing here can be scrolled, so nothing was done")
        return if (gestures.swipe(service, target.bounds, direction)) {
            ActionResult.Ok()
        } else {
            ActionResult.Failed("The swipe was cancelled")
        }
    }

    private suspend fun swipe(
        service: AgentAccessibilityService,
        action: AgentAction.Swipe,
        screen: ScreenSnapshot,
    ): ActionResult {
        if (reader.targetWindow(service)?.id != screen.windowId) return moved
        val bounds = screen.root?.bounds ?: return moved
        val done = if (action.id == null) {
            gestures.swipe(service, bounds, if (action.direction == SwipeDirection.UP) ScrollDirection.DOWN else ScrollDirection.UP)
        } else {
            val node = screen.nodes[action.id] ?: return ActionResult.Failed("There is no element ${action.id} on the latest screen")
            val start = refreshed(node)?.node?.bounds ?: return gone
            gestures.fling(service, start, bounds, action.direction)
        }
        return if (done) ActionResult.Ok() else ActionResult.Failed("The swipe was cancelled")
    }

    // Models often name a title or a row, and mean the list it belongs to.
    private fun scrollTarget(node: UiNode, screen: ScreenSnapshot): UiNode =
        (sequenceOf(node) + node.ancestors()).firstOrNull { it.scrollable }
            ?: screen.root?.descendants()?.firstOrNull { it.scrollable && it.visible }
            ?: node

    // Forward and backward carry no axis, so sideways they count only in something that is known to move sideways.
    private fun scrollActions(direction: ScrollDirection, sideways: Boolean): List<AccessibilityAction> = when (direction) {
        ScrollDirection.DOWN -> listOf(AccessibilityAction.ACTION_SCROLL_DOWN, AccessibilityAction.ACTION_SCROLL_FORWARD)
        ScrollDirection.UP -> listOf(AccessibilityAction.ACTION_SCROLL_UP, AccessibilityAction.ACTION_SCROLL_BACKWARD)
        ScrollDirection.LEFT -> listOfNotNull(
            AccessibilityAction.ACTION_SCROLL_LEFT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) AccessibilityAction.ACTION_PAGE_LEFT else null,
            AccessibilityAction.ACTION_SCROLL_BACKWARD.takeIf { sideways },
        )
        ScrollDirection.RIGHT -> listOfNotNull(
            AccessibilityAction.ACTION_SCROLL_RIGHT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) AccessibilityAction.ACTION_PAGE_RIGHT else null,
            AccessibilityAction.ACTION_SCROLL_FORWARD.takeIf { sideways },
        )
    }

    private fun AccessibilityNodeInfo.isSideways(): Boolean =
        collectionInfo?.let { it.columnCount > maxOf(1, it.rowCount) }
            ?: listOf("ViewPager", "HorizontalScrollView").any { className?.contains(it) == true }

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
        closePanels(service)
        val before = inFront(service)
        if (!apps.launch(app)) return ActionResult.Failed("${app.label} could not be opened")
        val opened = withTimeoutOrNull(APP_START_MILLIS) { while (inFront(service) != app.packageName) delay(APP_POLL_MILLIS) }
        if (opened != null) return ActionResult.Ok("Opened ${app.label}")
        val front = inFront(service)
        val name = front?.let(reader::appLabel) ?: "Something else"
        // Some apps show pages of another package, so this can be the app itself, or something in its way.
        return ActionResult.Ok("Started ${app.label}, and \"$name\" is ${if (front == before) "still" else "now"} in front")
    }

    private fun inFront(service: AgentAccessibilityService): String? = reader.targetWindow(service)?.root?.packageName?.toString()

    // An app opens behind the notification shade and stays there.
    private suspend fun closePanels(service: AgentAccessibilityService) {
        repeat(MAX_PANELS) {
            if (reader.targetWindow(service)?.isSystemPanel() != true) return
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            withTimeoutOrNull(EFFECT_MILLIS) { while (reader.targetWindow(service)?.isSystemPanel() == true) delay(POLL_MILLIS) }
        }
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
        const val KEY_EFFECT_MILLIS = 2_000L
        const val EFFECT_MILLIS = 1_000L
        const val POLL_MILLIS = 150L
        const val MAX_PANELS = 3
        const val FULL_SHARE = 0.85f
        const val SYSTEM_UI = "com.android.systemui"
        val moved = ActionResult.Failed("The screen changed before the action ran, so nothing was done")
        val gone = ActionResult.Failed("That element changed or is gone, so nothing was done")
    }
}
