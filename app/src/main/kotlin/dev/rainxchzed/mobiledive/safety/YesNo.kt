package dev.rainxchzed.mobiledive.safety

object YesNo {
    private val yes = setOf("yes", "yeah", "yep", "да")
    private val no = setOf("no", "nope", "нет")
    private val edges = Regex("""^[^\p{L}]+|[^\p{L}]+$""")

    // True or false for a single yes or no word, and null for anything else, even "yes but not now".
    fun parse(transcript: String): Boolean? = when (transcript.replace(edges, "").lowercase()) {
        in yes -> true
        in no -> false
        else -> null
    }
}
