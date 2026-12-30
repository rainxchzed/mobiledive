package dev.rainxchzed.mobiledive.accessibility

class SerializedScreen(val text: String, val nodes: Map<String, UiNode>)

object ScreenSerializer {
    const val MAX_CHARS = 6_000
    const val MAX_LABEL = 80
    private const val MAX_INDENT = 8
    private const val FOOTER_ROOM = 80
    private val whitespace = Regex("\\s+")

    fun serialize(
        packageName: String,
        appLabel: String,
        root: UiNode?,
        maxChars: Int = MAX_CHARS,
    ): SerializedScreen {
        val out = StringBuilder(header(packageName, appLabel))
        val nodes = LinkedHashMap<String, UiNode>()
        var skipped = 0

        fun visit(node: UiNode, depth: Int, parentLabel: String?) {
            val keep = isKept(node) && (node.interactive || node.label != parentLabel)
            if (keep) {
                val line = "\n" + " ".repeat(depth.coerceAtMost(MAX_INDENT)) + line("n${nodes.size + 1}", node)
                if (skipped == 0 && out.length + line.length <= maxChars - FOOTER_ROOM) {
                    nodes["n${nodes.size + 1}"] = node
                    out.append(line)
                } else {
                    skipped++
                }
            }
            val label = if (keep) node.label else parentLabel
            node.children.forEach { visit(it, if (keep) depth + 1 else depth, label) }
        }

        root?.let { visit(it, 0, null) }
        if (nodes.isEmpty() && skipped == 0) out.append("\n(nothing readable on this screen)")
        if (skipped > 0) out.append("\n($skipped more elements not shown)")
        return SerializedScreen(out.toString(), nodes)
    }

    fun header(packageName: String, appLabel: String): String = "App: ${clean(appLabel)} ($packageName)"

    fun clean(raw: String): String {
        val oneLine = raw.trim().replace(whitespace, " ").replace('"', '\'')
        return if (oneLine.length <= MAX_LABEL) oneLine else oneLine.take(MAX_LABEL - 1).trimEnd() + "…"
    }

    private fun isKept(node: UiNode): Boolean =
        node.visible && !node.bounds.isEmpty && (node.label != null || node.interactive)

    private fun line(id: String, node: UiNode): String = buildString {
        append(id).append(' ').append(role(node))
        val label = node.label
        if (label != null) {
            append(" \"").append(clean(label)).append('"')
        } else if (node.descendants().none { it.visible && it.label != null }) {
            node.idWords?.let { append(" id=\"").append(clean(it)).append('"') }
        }
        if (node.editable && node.hint != null && node.hint != label) {
            append(" hint=\"").append(clean(node.hint)).append('"')
        }
        node.enter?.let { append(" enter=").append(it.name.lowercase()) }
        flags(node).forEach { append(' ').append(it) }
    }

    private fun flags(node: UiNode): List<String> = buildList {
        if (node.clickable && !node.editable) add("clickable")
        if (node.longClickable && !node.clickable) add("long-clickable")
        if (node.editable) add("editable")
        if (node.scrollable) add("scrollable")
        if (node.checkable) add(if (node.checked) "checked" else "unchecked")
        if (node.password) add("password")
        if (node.selected) add("selected")
        if (!node.enabled) add("disabled")
    }

    private fun role(node: UiNode): String {
        val name = node.className.substringAfterLast('.')
        return when {
            node.editable -> "field"
            "Switch" in name || "ToggleButton" in name -> "switch"
            "CheckBox" in name || name == "CheckedTextView" -> "checkbox"
            "RadioButton" in name -> "radio"
            "SeekBar" in name || "Slider" in name -> "slider"
            "Button" in name -> "button"
            "Spinner" in name -> "dropdown"
            name == "WebView" -> "web"
            node.scrollable || "RecyclerView" in name || "ListView" in name -> "list"
            "Image" in name -> if (node.clickable) "button" else "image"
            "ProgressBar" in name -> "progress"
            node.checkable -> "checkbox"
            "Text" in name -> "text"
            node.clickable -> "item"
            node.label != null -> "text"
            else -> "group"
        }
    }
}
