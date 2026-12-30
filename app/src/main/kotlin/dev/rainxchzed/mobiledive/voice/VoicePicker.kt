package dev.rainxchzed.mobiledive.voice

import java.util.Locale

data class VoiceOption(
    val name: String,
    val locale: Locale,
    val quality: Int,
    val latency: Int,
    val needsNetwork: Boolean,
)

object VoicePicker {
    // Voices for the language, best first. The same country wins over a better voice with another accent.
    fun rank(voices: List<VoiceOption>, language: Locale, online: Boolean): List<VoiceOption> {
        val usable = voices.filter { it.locale.isoLanguage() == language.isoLanguage() && (online || !it.needsNetwork) }
        val sameCountry = usable.filter { language.country.isNotEmpty() && it.locale.isoCountry() == language.isoCountry() }
        return sameCountry.ifEmpty { usable }.sortedWith(
            compareByDescending<VoiceOption> { it.quality }
                .thenBy { it.latency }
                .thenBy { it.needsNetwork }
                .thenBy { it.name },
        )
    }

    fun choose(voices: List<VoiceOption>, language: Locale, online: Boolean, wanted: String?): VoiceOption? {
        val ranked = rank(voices, language, online)
        return ranked.firstOrNull { it.name == wanted } ?: ranked.firstOrNull()
    }

    // Some engines still use three-letter codes, such as eng and USA.
    private fun Locale.isoLanguage(): String = runCatching { isO3Language }.getOrDefault(language)

    private fun Locale.isoCountry(): String = runCatching { isO3Country }.getOrDefault(country)
}
