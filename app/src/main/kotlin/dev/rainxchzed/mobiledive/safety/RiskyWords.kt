package dev.rainxchzed.mobiledive.safety

// Finds words such as "send" in a label. A trailing * matches any ending, which Russian needs.
class RiskyWords(words: List<String>) {
    private val entries = words.mapNotNull { word ->
        val tokens = word.lowercase().split(' ').map(::fold).filter { it.trim('*').isNotEmpty() }
        if (tokens.isEmpty()) null else word to tokens
    }

    fun find(text: String): List<String> {
        val tokens = words(text)
        return entries.filter { (_, wanted) -> tokens.windowed(wanted.size).any { matches(it, wanted) } }.map { it.first }
    }

    private fun matches(tokens: List<String>, wanted: List<String>) = tokens.indices.all { index ->
        val word = wanted[index]
        if (word.endsWith('*')) tokens[index].startsWith(word.trimEnd('*')) else tokens[index] == word
    }

    companion object {
        private val sending = listOf("send", "отправ*", "послать", "пошли*")
        private val deleting =
            listOf("delete", "remove", "move to trash", "move to bin", "move to recycle bin", "удал*", "стереть")
        private val paying = listOf(
            listOf("pay", "payment", "оплат*", "заплат*", "платеж*"),
            listOf("buy", "purchase", "купить", "покупк*", "приобрести"),
            listOf("order", "заказать", "заказ"),
            listOf("transfer", "перевести", "перевод"),
        )

        // Words in one list mean the same thing.
        private val meanings = listOf(sending) + paying + listOf(
            deleting,
            listOf("install", "установить", "установка"),
            listOf("uninstall", "деинсталл*"),
            listOf("publish", "post", "опублик*", "публик*"),
            listOf("subscribe", "подписаться", "подписка", "оформить"),
            listOf("submit"),
            listOf("confirm", "подтвер*"),
            listOf("close all", "clear all", "закрыть все", "очистить все"),
        )

        // These say nothing about what will happen, so any other risky word may explain them.
        private val vague = setOf("submit", "confirm", "подтвер*")

        val defaults: List<String> = meanings.flatten()

        fun explains(question: List<String>, label: List<String>): Boolean = label.all { risky ->
            if (risky in vague) return@all question.isNotEmpty()
            val meaning = meanings.firstOrNull { risky in it } ?: listOf(risky)
            question.any { it in meaning }
        }

        fun isSending(word: String) = word in sending

        fun isDeleting(word: String) = word in deleting

        fun isPaying(word: String) = paying.any { word in it }
    }
}

private val separators = Regex("""[^\p{L}\p{N}]+""")

// Lower case words without punctuation, so labels and speech can be compared.
fun words(text: String): List<String> = text.lowercase().split(separators).filter { it.isNotEmpty() }.map(::fold)

private fun fold(word: String) = word.replace('ё', 'е')
