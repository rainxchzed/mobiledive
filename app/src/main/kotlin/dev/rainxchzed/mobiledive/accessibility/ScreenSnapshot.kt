package dev.rainxchzed.mobiledive.accessibility

data class ScreenSnapshot(
    val packageName: String,
    val appLabel: String,
    val windowId: Int,
    val windowTitle: String?,
    val root: UiNode?,
    val text: String,
    val nodes: Map<String, UiNode>,
    val hidden: Boolean = false,
)
