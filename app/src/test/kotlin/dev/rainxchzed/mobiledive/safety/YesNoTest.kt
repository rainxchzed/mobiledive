package dev.rainxchzed.mobiledive.safety

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YesNoTest {
    @Test
    fun `a single yes or no word counts in English, Russian and Uzbek`() {
        listOf("yes", "Yes.", " YES ", "да", "Да!", "ha", "Ha.").forEach { assertEquals(it, true, YesNo.parse(it)) }
        listOf("no", "No.", "нет", "Нет!", "yo'q", "Yo’q.", "yoʻq", "yo`q", "yoq").forEach { assertEquals(it, false, YesNo.parse(it)) }
    }

    @Test
    fun `only a clear yes allows`() {
        assertEquals(Decision.ALLOWED, YesNo.decide("yes"))
        assertEquals(Decision.DENIED, YesNo.decide("нет"))
        assertEquals(Decision.UNCLEAR, YesNo.decide("yes please"))
        assertEquals(Decision.UNCLEAR, YesNo.decide(""))
    }

    @Test
    fun `anything longer or different does not count`() {
        listOf("", "yes please", "yes no", "yes yes", "oh yes", "да нет", "да да", "yesterday", "send it", "ok", "I said yes", "ha ha", "ha yo'q")
            .forEach { assertNull(it, YesNo.parse(it)) }
    }
}
