package dev.rainxchzed.mobiledive.accessibility

import android.content.Context
import android.content.pm.PackageManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

class ScreenReader(private val context: Context, private val connection: AccessibilityConnection) {

    fun capture(): ScreenSnapshot? {
        val service = connection.service.value ?: return null
        val window = targetWindow(service)
        val rootInfo = window?.root ?: service.rootInActiveWindow?.takeUnless(::isOwnOverlay)
        val packageName = rootInfo?.packageName?.toString().orEmpty()
        val appLabel = appLabel(packageName)
        val root = rootInfo?.let(NodeReader::read)
        val screen = ScreenSerializer.serialize(packageName, appLabel, root)
        return ScreenSnapshot(
            packageName = packageName,
            appLabel = appLabel,
            windowId = rootInfo?.windowId ?: NO_WINDOW,
            windowTitle = window?.title?.toString(),
            root = root,
            text = screen.text,
            nodes = screen.nodes,
        )
    }

    // Touching the bubble can make it the active window, so overlays and the keyboard are never the target.
    fun targetWindow(service: AgentAccessibilityService): AccessibilityWindowInfo? {
        val candidates = service.windows.filter {
            it.type == AccessibilityWindowInfo.TYPE_APPLICATION || it.type == AccessibilityWindowInfo.TYPE_SYSTEM
        }
        return candidates.firstOrNull { it.isActive }
            ?: candidates.firstOrNull { it.isFocused }
            ?: candidates.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.maxByOrNull { it.layer }
    }

    private fun isOwnOverlay(root: AccessibilityNodeInfo): Boolean =
        root.window?.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY

    fun appLabel(packageName: String): String = try {
        val packages = context.packageManager
        packages.getApplicationLabel(packages.getApplicationInfo(packageName, 0)).toString()
    } catch (_: PackageManager.NameNotFoundException) {
        packageName.ifEmpty { "Unknown" }
    }

    companion object {
        const val NO_WINDOW = -1
    }
}
