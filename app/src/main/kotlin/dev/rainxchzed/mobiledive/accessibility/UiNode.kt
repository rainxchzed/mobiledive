package dev.rainxchzed.mobiledive.accessibility

// What the Enter key of the keyboard does in a field, when Android says so.
enum class EnterKey { SEARCH, SEND, GO, NEXT, DONE }

data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val isEmpty: Boolean get() = width <= 0 || height <= 0

    fun contains(x: Int, y: Int): Boolean = x in left until right && y in top until bottom
}

class UiNode(
    val className: String = "",
    val text: String? = null,
    val description: String? = null,
    val hint: String? = null,
    val viewId: String? = null,
    val visible: Boolean = true,
    val clickable: Boolean = false,
    val longClickable: Boolean = false,
    val editable: Boolean = false,
    val scrollable: Boolean = false,
    val checkable: Boolean = false,
    val checked: Boolean = false,
    val password: Boolean = false,
    val enabled: Boolean = true,
    val selected: Boolean = false,
    val enter: EnterKey? = null,
    val bounds: Bounds = Bounds(0, 0, 100, 100),
    val children: List<UiNode> = emptyList(),
    val handle: Any? = null,
) {
    var parent: UiNode? = null
        private set

    init {
        children.forEach { it.parent = this }
    }

    val label: String?
        get() = (text.takeUnless { password }).notBlank() ?: description.notBlank() ?: hint.notBlank()

    val interactive: Boolean
        get() = clickable || editable || scrollable || checkable

    // The view id in words, for icon buttons that ship without a description.
    val idWords: String?
        get() = viewId?.substringAfterLast('/')?.replace('_', ' ').notBlank()

    fun descendants(): Sequence<UiNode> = children.asSequence().flatMap { sequenceOf(it) + it.descendants() }

    fun ancestors(): Sequence<UiNode> = generateSequence(parent) { it.parent }

    fun clickTarget(): UiNode? = (sequenceOf(this) + ancestors()).firstOrNull { it.clickable }

    // The text shown in an empty field. Some apps draw it as a separate text inside the field.
    fun placeholders(): List<String> =
        if (text.notBlank() != null) emptyList() else descendants().filter { it.visible }.mapNotNull { it.label }.toList()

    // Models often name the label inside a text field instead of the field.
    fun field(): UiNode = (sequenceOf(this) + ancestors()).firstOrNull { it.editable } ?: this

    // A name a person would recognise: own label, else the text inside, else the view id.
    fun readableName(): String? =
        label
            ?: descendants().filter { it.visible }.mapNotNull { it.label }.take(2).joinToString(", ").notBlank()
            ?: idWords
}

private fun String?.notBlank(): String? = this?.takeIf { it.isNotBlank() }
