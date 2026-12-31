package dev.rainxchzed.mobiledive.safety

// Finds words such as "send" in a label. A trailing * matches any ending, which Russian needs.
class RiskyWords(words: List<String>) {
    private val entries = words.mapNotNull { word ->
        val tokens = joined(word).lowercase().split(' ').map(::fold).filter { it.trim('*').isNotEmpty() }
        if (tokens.isEmpty()) null else word to tokens
    }

    fun find(text: String): List<String> {
        val tokens = words(joined(text))
        return entries.filter { (_, wanted) -> tokens.windowed(wanted.size).any { matches(it, wanted) } }.map { it.first }
    }

    // Uzbek has an apostrophe inside its letters, and every keyboard types another one.
    private fun joined(text: String) = text.replace(apostrophes, "")

    private fun matches(tokens: List<String>, wanted: List<String>) = tokens.indices.all { index ->
        val word = wanted[index]
        if (word.endsWith('*')) tokens[index].startsWith(word.trimEnd('*')) else tokens[index] == word
    }

    companion object {
        private val sending = listOf("send", "отправ*", "послать", "пошли*", "yuborish", "jo'natish")
        private val deleting =
            listOf("delete", "remove", "move to trash", "move to bin", "move to recycle bin", "удал*", "стереть", "o'chirish", "o'chirib tashlash", "olib tashlash")
        private val paying = listOf(
            listOf("pay", "payment", "оплат*", "заплат*", "платеж*", "to'lash", "to'lov*"),
            listOf("buy", "purchase", "купить", "покупк*", "приобрести", "sotib olish"),
            listOf("order", "заказать", "заказ", "buyurtma berish"),
            listOf("transfer", "перевести", "перевод", "pul o'tkazish"),
        )

        private val subscribing = listOf("subscribe", "подписаться", "подписка", "оформить", "obuna bo'lish")

        // The short forms are what Samsung writes on its buttons.
        private val calling = listOf(
            "call", "dial", "позвонить", "позвоните", "перезвонить", "перезвоните", "звонок", "вызов", "выз",
            "qo'ng'iroq", "qo'ng'irog'i", "qo'ng'irog'ini", "qo'ng'iroqni qaytarish", "qo'ng'ir", "qo'ng'", "ov li qo'n", "terish",
        )
        private val videoCalling = listOf(
            "video call", "видеозвон*", "видеовызов", "video qo'ng'iroq", "video qo'ng'irog'i", "video chaqiruvi", "video qo'n", "video qg'q",
        )
        private val joining = listOf("join", "rejoin", "присоедин*", "вступить", "qo'shilish")
        private val besideTyping = listOf(
            listOf("share", "поделиться", "ulashish"),
            listOf("follow"),
            listOf(
                "block", "add to blocked", "заблок*", "блокировать", "блокировка", "блокир",
                "bloklash", "bloklang", "raqamni blk", "bloklangan raqamlarga qo'shish",
            ),
            listOf("log out", "logout", "sign out", "выйти", "выход", "chiqish"),
        )
        private val everyday = (listOf(calling, videoCalling, joining) + besideTyping).flatten().toSet()

        // Hanging up, a chat that says "call me", and Uzbek for "view", which ends like "log out".
        private val harmless = Regex("""(?<!\p{L})((end|leave|decline) call|call me|ko['’‘ʻʼ`´]rib chiqish)(?!\p{L})""", RegexOption.IGNORE_CASE)

        // Words in one list mean the same thing.
        private val meanings = listOf(sending) + paying + listOf(
            deleting,
            listOf("install", "установить", "установка", "o'rnatish"),
            listOf("uninstall", "деинсталл*"),
            listOf("publish", "post", "опублик*", "публик*"),
            subscribing,
            listOf("submit"),
            listOf("confirm", "подтвер*", "tasdiqlash"),
            listOf("close all", "clear all", "закрыть все", "очистить все"),
            calling,
            videoCalling,
            joining,
        ) + besideTyping

        // These say nothing about what will happen, so any other risky word may explain them.
        private val vague = setOf("submit", "confirm", "подтвер*", "tasdiqlash")
        private val payingWords = RiskyWords(paying.flatten())
        private const val CODES = "usd|eur|gbp|rub|uzs|kzt"
        private const val NAMES = """руб(л\p{L}*)?|р|сум(ов)?|сўм|sum|so['’‘ʻʼ`´]m\p{L}*|som|тенге|тг|евро|доллар\p{L}*|euros?|dollars?"""
        private const val GAP = """[\s\u00A0\u202F]?"""
        private const val NUMBER = """\d([\d\s\u00A0\u202F.,]*\d)?"""
        private val amount =
            Regex("""(\p{Sc}|(?<!\p{L})($CODES))$GAP$NUMBER|$NUMBER$GAP(\p{Sc}|($CODES|$NAMES)(?!\p{L}))""", RegexOption.IGNORE_CASE)

        val defaults: List<String> = meanings.flatten()

        fun explains(question: List<String>, label: List<String>): Boolean = label.all { risky ->
            if (risky in vague) return@all question.isNotEmpty()
            val meaning = meanings.firstOrNull { risky in it } ?: listOf(risky)
            question.any { it in meaning }
        }

        fun isSending(word: String) = word in sending

        fun isDeleting(word: String) = word in deleting

        fun isPaying(word: String) = paying.any { word in it }

        // Messages and mails are full of these, so they need a closer look than "delete".
        fun isEveryday(word: String) = word in everyday

        fun withoutHarmless(label: String) = label.replace(harmless, "")

        // Enter in a field can send, call or join, but it never presses these.
        fun isBesideTyping(word: String) = besideTyping.any { word in it }

        // Whether pressing it pays depends on the page it is on.
        fun mayPay(word: String) = word in vague || word in subscribing

        fun withoutAmounts(label: String) = label.replace(amount, "")

        fun speaksOfMoney(label: String) = payingWords.find(label).isNotEmpty() || amount.containsMatchIn(label)
    }
}

private val apostrophes = Regex("['’‘ʻʼ`´]")
private val separators = Regex("""[^\p{L}\p{N}]+""")

// Lower case words without punctuation, so labels and speech can be compared.
fun words(text: String): List<String> = text.lowercase().split(separators).filter { it.isNotEmpty() }.map(::fold)

private fun fold(word: String) = word.replace('ё', 'е')
