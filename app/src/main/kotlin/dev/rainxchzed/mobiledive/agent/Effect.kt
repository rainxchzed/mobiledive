package dev.rainxchzed.mobiledive.agent

import dev.rainxchzed.mobiledive.accessibility.ScreenSnapshot
import dev.rainxchzed.mobiledive.accessibility.UiNode
import dev.rainxchzed.mobiledive.data.InstalledApp

// Whether the new screen itself proves that an action worked. When in doubt it doesn't, and the model looks again.
fun showsEffect(
    action: AgentAction,
    before: ScreenSnapshot,
    after: ScreenSnapshot,
    app: InstalledApp?,
    inSettings: Boolean,
): Boolean = when (action) {
    is AgentAction.OpenApp -> app != null && app.packageName == after.packageName && app.label.equals(action.name, ignoreCase = true)
    is AgentAction.Tap -> before.nodes[action.id]?.let { isDone(rowOf(it.clickTarget() ?: it), after, inSettings) } == true
    is AgentAction.Press -> before.text.withoutNumbers() != after.text.withoutNumbers()
    else -> false
}

// Samsung names a switch only "On" or "Off", and the row around it says what it is for.
private fun rowOf(node: UiNode): UiNode = if (node.checkable) node.ancestors().firstOrNull { it.clickable } ?: node else node

private fun isDone(tapped: UiNode, after: ScreenSnapshot, inSettings: Boolean): Boolean {
    val name = tapped.nameNode()?.label ?: return false
    val shown = after.root?.descendants().orEmpty().filter { it.visible }.toList()
    // The words of a search are only what was looked for.
    val named = shown.filter { node -> node.nameNode()?.let { it.label == name && !it.isSearch() } == true }
    val switches = tapped.switches()
    if (switches.isNotEmpty()) {
        return named.any { row -> row.place() == tapped.place() && row.switches().let { it.size == switches.size && it != switches } }
    }
    // The page of a setting is only the way to its switch or button.
    if (inSettings || shown.any { it.checkable }) return false
    // A page with the name of what opened it. A row that only changed its text, or a tab, is still in its place.
    return named.isNotEmpty() && named.none { it.look() == tapped.look() || it.place() == tapped.place() }
}

private fun UiNode.shown() = sequenceOf(this) + descendants().filter { it.visible }

private fun UiNode.nameNode(): UiNode? = shown().firstOrNull { it.label != null }

private fun UiNode.isSearch() = editable || idWords.orEmpty().lowercase().let { "search" in it || "query" in it }

private fun UiNode.switches(): List<Boolean> = shown().filter { it.checkable }.map { it.checked }.toList()

private fun UiNode.look() = shown().map { it.label?.withoutNumbers() to it.clickable }.toList()

private fun UiNode.place() = (clickTarget() ?: this).bounds.let { it.left to it.top }

// Clocks and progress change by themselves.
private fun String.withoutNumbers() = filterNot(Char::isDigit)
