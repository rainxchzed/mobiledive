package dev.rainxchzed.mobiledive.accessibility

import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo

object NodeReader {
    private const val MAX_DEPTH = 80
    private const val MAX_NODES = 3_000

    fun read(root: AccessibilityNodeInfo): UiNode {
        var budget = MAX_NODES

        fun convert(info: AccessibilityNodeInfo, depth: Int): UiNode {
            budget--
            val children = if (depth >= MAX_DEPTH) emptyList() else buildList {
                for (index in 0 until info.childCount) {
                    if (budget <= 0) break
                    info.getChild(index)?.let { add(convert(it, depth + 1)) }
                }
            }
            return info.toUiNode(children)
        }

        return convert(root, 0)
    }

    private fun AccessibilityNodeInfo.toUiNode(children: List<UiNode>): UiNode {
        val rect = Rect().also(::getBoundsInScreen)
        val showsHint = isShowingHintText
        return UiNode(
            className = className?.toString().orEmpty(),
            text = text?.toString().takeUnless { showsHint || isPassword },
            description = contentDescription?.toString() ?: stateText(),
            hint = hintText?.toString() ?: text?.toString().takeIf { showsHint },
            viewId = viewIdResourceName,
            visible = isVisibleToUser,
            clickable = isClickable,
            longClickable = isLongClickable,
            editable = isEditable,
            scrollable = isScrollable,
            checkable = isCheckable,
            checked = isCheckedCompat(),
            password = isPassword,
            enabled = isEnabled,
            selected = isSelected,
            bounds = Bounds(rect.left, rect.top, rect.right, rect.bottom),
            children = children,
            handle = this,
        )
    }

    // Checkable nodes already report checked or unchecked, so their state text would only repeat it.
    private fun AccessibilityNodeInfo.stateText(): String? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !isCheckable) stateDescription?.toString() else null

    @Suppress("DEPRECATION")
    private fun AccessibilityNodeInfo.isCheckedCompat(): Boolean = isChecked
}
