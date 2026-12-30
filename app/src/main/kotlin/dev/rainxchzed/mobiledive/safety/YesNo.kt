package dev.rainxchzed.mobiledive.safety

enum class Decision { ALLOWED, DENIED, UNCLEAR }

object YesNo {
    private val yes = setOf("yes", "yeah", "yep", "да", "ha")
    private val no = setOf("no", "nope", "нет", "yo'q", "yoq")
    private val edges = Regex("""^[^\p{L}]+|[^\p{L}]+$""")
    private val apostrophes = Regex("[’‘ʻʼ`´]")

    // True or false for a single yes or no word, and null for anything else, even "yes but not now".
    fun parse(transcript: String): Boolean? = when (transcript.replace(apostrophes, "'").replace(edges, "").lowercase()) {
        in yes -> true
        in no -> false
        else -> null
    }

    fun decide(transcript: String): Decision = when (parse(transcript)) {
        true -> Decision.ALLOWED
        false -> Decision.DENIED
        null -> Decision.UNCLEAR
    }
}
