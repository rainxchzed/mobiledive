package dev.rainxchzed.mobiledive.safety

import dev.rainxchzed.mobiledive.accessibility.ScreenSnapshot
import dev.rainxchzed.mobiledive.accessibility.UiNode

// Says back what is about to happen, but only when the owner asked for exactly that. Otherwise the answer is null.
class SaidBack(private val ownerWords: () -> OwnerWords) {

    fun send(screen: ScreenSnapshot, message: String?): String? {
        // A bare number can be an amount of money.
        if (message == null || message.none(Char::isLetter)) return null
        val words = ownerWords()
        val name = headerLabels(screen).firstOrNull { words.askedToSend(message, it, screen.appLabel) } ?: return null
        return "Sending \"${message.trim()}\" to ${name.trim()}."
    }

    // Counts only when the screen itself says that the item can be brought back.
    fun delete(screen: ScreenSnapshot): String? {
        val nodes = visibleNodes(screen)
        val labels = nodes.mapNotNull { it.label }
        val canComeBack = labels.any(undoable::containsMatchIn) && labels.none { permanent.containsMatchIn(it) || several.containsMatchIn(it) }
        if (!canComeBack) return null
        val titles = nodes.filterNot(::isInList).mapNotNull { it.label }
        val name = ownerWords().askedToDelete(screen.appLabel) { name ->
            titles.firstOrNull { words(it) == name } ?: name.joinToString(" ").takeIf { titles.any { title -> asksAbout(title, name) } }
        } ?: return null
        return "Moving \"${name.trim()}\" to the trash."
    }

    // The text that is about to be sent, when only one field has text in it. Address bars and search fields don't count.
    fun typedMessage(screen: ScreenSnapshot, isSearch: (UiNode) -> Boolean): String? = visibleNodes(screen)
        .filter { it.editable && !it.password && !it.text.isNullOrBlank() && !isSearch(it) }
        .singleOrNull()?.text

    // The text in the fields, the top of the page and most of the list have to be the same as when the owner was asked.
    fun isSamePlace(asked: ScreenSnapshot, now: ScreenSnapshot, question: String): Boolean {
        val list = listLabels(asked)
        return typed(asked) == typed(now) && isSameTop(asked, now, words(question)) &&
            list.count(listLabels(now)::contains) * 2 >= list.size
    }

    // One line may differ, such as "online", when the question named who or what the page is about and that still stands there.
    private fun isSameTop(asked: ScreenSnapshot, now: ScreenSnapshot, question: List<String>): Boolean {
        // Telegram has the name and the status in one label, and each of them once more.
        val before = headerLabels(asked).flatMap(String::lines).toSet()
        val after = headerLabels(now).flatMap(String::lines).toSet()
        if (before == after) return true
        val named = header(asked).filterNot { it.clickable }.flatMap { it.label?.lines().orEmpty() }.filter { isNamed(it, question) }
        return named.isNotEmpty() && after.containsAll(named) && (before - after).size <= 1 && (after - before).size <= 1
    }

    // Questions often have only the first name, and Russian changes its ending.
    private fun isNamed(label: String, question: List<String>): Boolean {
        val name = words(label).firstOrNull { it.length >= MIN_NAME } ?: return false
        return question.any { it.dropLast(1) == name.dropLast(1) || it.startsWith(name.take(maxOf(MIN_NAME, name.length - 1))) }
    }

    private fun typed(screen: ScreenSnapshot) = visibleNodes(screen).filter { it.editable && !it.password }.map { it.text.orEmpty() }

    private fun listLabels(screen: ScreenSnapshot): Set<String> =
        visibleNodes(screen).filter { !it.editable && isInList(it) }.mapNotNullTo(mutableSetOf()) { it.label }

    // A question such as: Move "Milk list" to trash?
    private fun asksAbout(label: String, name: List<String>): Boolean {
        val words = words(label)
        return ("delete" in words || "remove" in words || undoable.containsMatchIn(label)) && words.windowed(name.size).any { it == name }
    }

    // Who a chat is with stands at the top. Names inside the chat itself can belong to anyone.
    private fun headerLabels(screen: ScreenSnapshot): List<String> = header(screen).mapNotNull { it.label }

    private fun header(screen: ScreenSnapshot): List<UiNode> {
        val bounds = screen.root?.bounds ?: return emptyList()
        val end = bounds.top + bounds.height / HEADER_SHARE
        return visibleNodes(screen).filter { !it.editable && it.bounds.bottom <= end && !isInList(it) }
    }

    private fun visibleNodes(screen: ScreenSnapshot): List<UiNode> =
        screen.root?.descendants().orEmpty().filter { it.visible }.toList()

    private fun isInList(node: UiNode) = node.ancestors().any { above ->
        val name = above.className.substringAfterLast('.')
        name != "WebView" && (above.scrollable || "RecyclerView" in name || "ListView" in name || "GridView" in name)
    }

    private companion object {
        const val HEADER_SHARE = 4
        const val MIN_NAME = 3
        val undoable = Regex(
            """\b(moved?|moves|moving|go|goes|sent)\b.{0,60}\bto (the |your )?(recycle |recycling )?(bin|trash)\b""" +
                """|\bcan (be )?(restored?|undone|undo|recovered)\b|\brecently deleted\b""",
            RegexOption.IGNORE_CASE,
        )
        val permanent = Regex("""permanent|forever|can['’]?t be |cannot be |won['’]t be able""", RegexOption.IGNORE_CASE)
        val several = Regex(
            """\b([2-9]|\d{2,})\s+(\w+\s+)?(selected|items|photos|images|videos|files|messages|conversations|notes|emails)\b""",
            RegexOption.IGNORE_CASE,
        )
    }
}
