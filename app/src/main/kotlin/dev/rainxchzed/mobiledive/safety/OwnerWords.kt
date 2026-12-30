package dev.rainxchzed.mobiledive.safety

// Something the owner said during a task. It is not sure when the recognizer was guessing.
data class Said(val text: String, val sure: Boolean = true)

// Checks an action against the owner's own words. Whatever isn't clearly asked for counts as not asked for.
// Said belongs to this task, and before is what they said for the task just before it in the same conversation.
class OwnerWords(said: List<Said>, before: List<Said> = emptyList()) {
    private val usable = said.isNotEmpty() && said.all { it.sure }

    // A null marks where one utterance ends and the next one begins.
    private val tokens: List<String?> = said.flatMap { words(it.text) + null }
    private val tokensBefore = if (before.all { it.sure }) before.flatMap { words(it.text) + null } else emptyList()

    // "Text Mom on my way", "send on my way to Mom", or the same spread over a question and its answer.
    fun askedToSend(message: String, to: String, app: String): Boolean {
        val text = words(message)
        val person = words(to)
        if (!usable || text.isEmpty() || person.isEmpty() || message.any(::isUnspoken)) return false
        val appWords = words(app)
        return positionsOf(sendVerbs).any { verb ->
            fits(inOrder(verb, person, text, appWords), appWords) { true } ||
                fits(inOrder(verb, text, person, appWords), appWords) { (_, name) -> tokens[name.first - 1].let { it == null || it == "to" } } ||
                // "Open my chat with Mom", and then "send on my way".
                fits(next(verb + 1, text, appWords)?.let(::listOf), appWords) { person in tokensBefore.windowed(person.size) }
        }
    }

    // Tries every name the owner may have meant, longest first, and returns what find makes of it.
    fun askedToDelete(app: String, find: (List<String>) -> String?): String? {
        if (!usable) return null
        val appWords = words(app)
        return positionsOf(deleteVerbs).firstNotNullOfOrNull { verb ->
            startsOfName(verb + 1).firstNotNullOfOrNull { start -> nameAt(start, appWords, find) }
        }
    }

    private fun nameAt(start: Int, app: List<String>, find: (List<String>) -> String?): String? =
        (MAX_NAME downTo 1).firstNotNullOfOrNull { size ->
            val span = start until start + size
            val name = span.mapNotNull(tokens::getOrNull)
            var end = start + size
            while (tokens.getOrNull(end) in things) end++
            val named = name.size == size && name.none { it in many } && name.any { it !in things && it !in links && it !in pointers }
            if (named && endsCleanly(end, app) && isNewest(end) && !heldBack(listOf(span))) find(name) else null
        }

    private fun startsOfName(first: Int): List<Int> = buildList {
        var start = first
        add(start)
        while (tokens.getOrNull(start).let { it != null && (it in links || it in things || it in introductions) }) add(++start)
    }

    private fun fits(spans: List<IntRange>?, app: List<String>, extra: (List<IntRange>) -> Boolean): Boolean =
        spans != null && (spans.last().last + 1).let { endsCleanly(it, app) && isNewest(it) } && !heldBack(spans) && extra(spans)

    private fun inOrder(verb: Int, first: List<String>, second: List<String>, app: List<String>): List<IntRange>? {
        val one = next(verb + 1, first, app) ?: return null
        val two = next(one.last + 1, second, app) ?: return null
        return listOf(one, two)
    }

    // Finds the phrase, with nothing but small linking words in front of it.
    private fun next(from: Int, phrase: List<String>, app: List<String>): IntRange? {
        var start = from
        while (start + phrase.size <= tokens.size) {
            if (tokens.subList(start, start + phrase.size) == phrase) return start until start + phrase.size
            val word = tokens[start]
            if (word != null && word !in links && word !in app) return null
            start++
        }
        return null
    }

    // Keeps "see you" from passing for "see you on Monday".
    private fun endsCleanly(at: Int, app: List<String>): Boolean {
        val word = tokens.getOrNull(at) ?: return true
        val after = tokens.getOrNull(at + 1)
        return word in endings || (word == "and" && after in commands) || (word in places && after in app)
    }

    // Whatever the owner said after the request may have changed it.
    private fun isNewest(end: Int) = tokens.drop(end).count { it == null } == 1

    // "Don't", "if" or "actually" anywhere else in the request makes it too unclear to act on.
    private fun heldBack(spans: List<IntRange>): Boolean =
        tokens.withIndex().any { (index, word) -> word in holdBacks && spans.none { index in it } }

    private fun positionsOf(verbs: Set<String>) = tokens.indices.filter { tokens[it] in verbs }

    // The recognizer never writes emoji, so the model must have added them.
    private fun isUnspoken(char: Char) = !char.isLetterOrDigit() && !char.isWhitespace() && char !in PUNCTUATION

    private companion object {
        const val MAX_NAME = 6
        const val PUNCTUATION = ".,!?'’\"“”-–—:;()…"
        val sendVerbs = setOf("send", "text", "message", "tell", "write", "reply")
        val deleteVerbs = setOf("delete", "remove", "erase", "trash")
        val links = setOf(
            "a", "an", "the", "to", "my", "message", "text", "sms", "note", "saying", "that", "says", "say", "with", "on", "in", "via",
            "using", "through", "him", "her", "them", "please", "and", "it", "just", "tell", "telling", "chat", "this",
        )
        val endings = setOf("please", "thanks", "then")
        val places = setOf("on", "in", "via", "using", "with", "from", "through")
        val commands = setOf("then", "send", "text", "message", "tell", "write", "reply", "open", "go", "set", "turn", "play", "show", "delete")
        val things = setOf(
            "note", "file", "photo", "picture", "image", "video", "email", "mail", "message", "chat", "conversation", "alarm", "event",
            "contact", "folder", "list", "song", "playlist", "document", "recording", "reminder", "task",
        )
        val introductions = setOf("called", "named", "titled")
        val pointers = setOf("one", "last", "first", "next", "these", "those", "here", "now")
        val many = setOf("all", "every", "everything", "everyone", "both", "any")
        val holdBacks = setOf(
            "no", "not", "don", "dont", "didn", "shouldn", "never", "nothing", "without", "unless", "except", "if", "when", "until", "after",
            "before", "wait", "hold", "stop", "cancel", "instead", "wrong", "actually", "later", "draft", "maybe", "forget",
        )
    }
}
