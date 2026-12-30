package dev.rainxchzed.mobiledive.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpokenCommandTest {
    @Test
    fun `knows a goodbye from a message with bye in it`() {
        for (text in listOf("bye", "Bye bye!", "ok, goodbye", "thank you, bye", "Пока")) assertTrue(text, SpokenCommand.isBye(text))
        for (text in listOf("", "text Mom bye", "buy milk", "bye the way open maps", "thanks")) assertFalse(text, SpokenCommand.isBye(text))
    }

    @Test
    fun `knows stop from a task that starts with stop`() {
        for (text in listOf("stop", "Stop it, please", "cancel that", "стоп", "отмена")) assertTrue(text, SpokenCommand.isStop(text))
        for (text in listOf("", "stop the music", "cancel my alarm", "don't stop")) assertFalse(text, SpokenCommand.isStop(text))
    }

    @Test
    fun `one word is enough to object`() {
        for (text in listOf("stop", "no no no", "oh wait", "please cancel it", "нет")) assertTrue(text, SpokenCommand.objects(text))
        for (text in listOf("", "yes", "nothing", "send it")) assertFalse(text, SpokenCommand.objects(text))
        assertTrue(SpokenCommand.agrees("yes, go ahead"))
        assertFalse(SpokenCommand.agrees(""))
        assertFalse(SpokenCommand.agrees("yes but later"))
    }
}
