package dev.rainxchzed.mobiledive.voice

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoicePickerTest {
    private fun voice(name: String, tag: String = "en-US", quality: Int = 400, latency: Int = 200, network: Boolean = false) =
        VoiceOption(name, Locale.forLanguageTag(tag), quality, latency, network)

    private fun best(vararg voices: VoiceOption, online: Boolean = true, wanted: String? = null) =
        VoicePicker.choose(voices.toList(), Locale.US, online, wanted)?.name

    @Test
    fun `takes quality first, then latency, then offline`() {
        assertEquals("b", best(voice("a", quality = 300, latency = 100), voice("b", quality = 500, latency = 400)))
        assertEquals("b", best(voice("a", latency = 300), voice("b", latency = 100)))
        assertEquals("b", best(voice("a", network = true), voice("b")))
    }

    @Test
    fun `uses only offline voices without a network`() {
        val voices = arrayOf(voice("cloud", quality = 500, network = true), voice("local", quality = 300))
        assertEquals("cloud", best(*voices))
        assertEquals("local", best(*voices, online = false))
    }

    @Test
    fun `prefers the same country and falls back to the language`() {
        assertEquals("us", best(voice("gb", "en-GB", quality = 500), voice("us", quality = 300)))
        assertEquals("gb", best(voice("gb", "en-GB"), voice("ru", "ru-RU", quality = 500)))
        assertNull(best(voice("ru", "ru-RU")))
    }

    @Test
    fun `keeps the chosen voice while it is usable`() {
        val voices = arrayOf(voice("best", quality = 500), voice("mine", quality = 300, network = true))
        assertEquals("mine", best(*voices, wanted = "mine"))
        assertEquals("best", best(*voices, wanted = "mine", online = false))
        assertEquals("best", best(*voices, wanted = "gone"))
    }
}
