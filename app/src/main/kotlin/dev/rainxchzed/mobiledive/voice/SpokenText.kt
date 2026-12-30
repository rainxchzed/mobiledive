package dev.rainxchzed.mobiledive.voice

object SpokenText {
    private val lineMarks = Regex("""^\s{0,3}(#{1,6}\s+|>\s?|[-*+]\s+|\d+[.)]\s+|```.*$|[-*_]{3,}\s*$)""", RegexOption.MULTILINE)
    private val link = Regex("""!?\[([^\]]*)]\([^)]*\)""")
    private val emphasis = listOf(
        Regex("""\*\*(.+?)\*\*"""),
        Regex("""(?<!\w)__(.+?)__(?!\w)"""),
        Regex("""~~(.+?)~~"""),
        Regex("""(?<![\w*])\*(?=\S)(.+?)(?<=\S)\*(?![\w*])"""),
        Regex("""(?<!\w)_(?=\S)(.+?)(?<=\S)_(?!\w)"""),
        Regex("""`([^`]*)`"""),
    )
    private val whitespace = Regex("""\s+""")

    // Drops markdown, so the voice never says "asterisk".
    fun plain(raw: String): String {
        val withoutMarks = raw.replace(lineMarks, "").replace(link, "$1").replace('|', ' ')
        return emphasis.fold(withoutMarks) { text, mark -> text.replace(mark, "$1") }.replace(whitespace, " ").trim()
    }
}
