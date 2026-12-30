package dev.rainxchzed.mobiledive.accessibility

import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.inputmethod.EditorInfo

object NodeReader {
    private const val MAX_DEPTH = 80
    private const val MAX_NODES = 3_000

    // The editor is the field the keyboard is open for, when the system tells.
    fun read(root: AccessibilityNodeInfo, editor: EditorInfo? = null): UiNode {
        var budget = MAX_NODES

        fun convert(info: AccessibilityNodeInfo, depth: Int): UiNode {
            budget--
            val children = if (depth >= MAX_DEPTH) emptyList() else buildList {
                for (index in 0 until info.childCount) {
                    if (budget <= 0) break
                    info.getChild(index)?.let { add(convert(it, depth + 1)) }
                }
            }
            return info.toUiNode(children, editor)
        }

        return convert(root, 0)
    }

    private fun AccessibilityNodeInfo.toUiNode(children: List<UiNode>, editor: EditorInfo?): UiNode {
        val rect = Rect().also(::getBoundsInScreen)
        val showsHint = isShowingHintText
        return UiNode(
            className = className?.toString().orEmpty(),
            text = text?.toString().takeUnless { showsHint || isPassword },
            description = contentDescription?.toString() ?: stateText(),
            hint = hintText?.toString() ?: text?.toString().takeIf { showsHint },
            viewId = viewIdResourceName,
            visible = isVisibleToUser,
            // Telegram's chat rows only offer the action. Without it they would be missing from the list.
            clickable = isClickable || AccessibilityAction.ACTION_CLICK in actionList,
            longClickable = isLongClickable,
            editable = isEditable,
            scrollable = isScrollable,
            checkable = isCheckable,
            checked = isCheckedCompat(),
            password = isPassword,
            enabled = isEnabled,
            selected = isSelected,
            enter = editor?.takeIf { belongsTo(it) }?.enterKey(),
            bounds = Bounds(rect.left, rect.top, rect.right, rect.bottom),
            children = children,
            handle = this,
        )
    }

    // Anything that doesn't fit means the keyboard is still on another field.
    private fun AccessibilityNodeInfo.belongsTo(editor: EditorInfo): Boolean {
        val hints = listOfNotNull(editor.hintText, hintText).map { it.toString() }.distinct()
        return isFocused && isEditable && editor.packageName == packageName?.toString() && hints.size < 2
    }

    private fun EditorInfo.enterKey(): EnterKey? = when (imeOptions and EditorInfo.IME_MASK_ACTION) {
        EditorInfo.IME_ACTION_SEARCH -> EnterKey.SEARCH
        EditorInfo.IME_ACTION_SEND -> EnterKey.SEND
        EditorInfo.IME_ACTION_GO -> EnterKey.GO
        EditorInfo.IME_ACTION_NEXT -> EnterKey.NEXT
        EditorInfo.IME_ACTION_DONE -> EnterKey.DONE
        else -> null
    }

    // Checkable nodes already report checked or unchecked, so their state text would only repeat it.
    private fun AccessibilityNodeInfo.stateText(): String? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !isCheckable) stateDescription?.toString() else null

    @Suppress("DEPRECATION")
    private fun AccessibilityNodeInfo.isCheckedCompat(): Boolean = isChecked
}
