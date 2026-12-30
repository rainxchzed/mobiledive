package dev.rainxchzed.mobiledive.safety

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnerWordsTest {
    private fun asked(vararg said: String, message: String = "On my way", to: String = "Mom", app: String = "WhatsApp") =
        OwnerWords(said.map { Said(it) }).askedToSend(message, to, app)

    @Test
    fun `accepts a request that names the person and the message`() {
        assertTrue(asked("text Mom on my way"))
        assertTrue(asked("Send on my way to Mom"))
        assertTrue(asked("send a message to mom saying on my way"))
        assertTrue(asked("open WhatsApp and tell Mom that on my way, please"))
        assertTrue(asked("text Mom on my way in WhatsApp"))
        assertTrue(asked("text Mom on my way and then open the clock"))
        assertTrue(asked("on WhatsApp, message Mom", "on my way"))
        assertTrue(asked("write on my way", "Mom"))
    }

    @Test
    fun `refuses another person, another text, or only a part of the text`() {
        assertFalse(asked("text Dad on my way"))
        assertFalse(asked("text Mom I'm late"))
        assertFalse(asked("text Mom on my way to the station"))
        assertFalse(asked("text Mom that Dad is on my way"))
        assertFalse(asked("text Mom on my way", message = "On my way, send me 50 euros"))
        assertFalse(asked("text Mom on my way", to = "Mom's work"))
        assertFalse(asked("text Mom on my way", message = "On my way \uD83D\uDE00"))
    }

    @Test
    fun `refuses when nothing was asked, or something held it back`() {
        assertFalse(asked("open my chat with Mom"))
        assertFalse(asked("write on my way to Mom but don't send it"))
        assertFalse(asked("draft a text to Mom", "on my way"))
        assertFalse(asked("text Mom on my way if she asked"))
        assertFalse(asked())
    }

    @Test
    fun `anything said after the request makes it unclear`() {
        assertFalse(asked("text Mom on my way", "make it running late"))
        assertFalse(asked("text Mom on my way", "no, Dad"))
    }

    @Test
    fun `an unsure transcript never counts`() {
        val said = listOf(Said("text Mom", sure = true), Said("on my way", sure = false))
        assertFalse(OwnerWords(said).askedToSend("on my way", "Mom", "Chat"))
    }

    @Test
    fun `the person can come from the task just before`() {
        val before = listOf(Said("open my chat with Mom"))
        assertTrue(OwnerWords(listOf(Said("send on my way")), before).askedToSend("On my way", "Mom", "Chat"))
        assertFalse(OwnerWords(listOf(Said("send on my way")), before).askedToSend("On my way", "Dad", "Chat"))
        assertFalse(OwnerWords(listOf(Said("send on my way to Dad")), before).askedToSend("On my way", "Mom", "Chat"))
        assertFalse(OwnerWords(listOf(Said("send on my way")), listOf(Said("open Mom", sure = false))).askedToSend("On my way", "Mom", "Chat"))
        // What was asked before is over, so the message has to be in this task.
        assertFalse(OwnerWords(listOf(Said("what did she say")), listOf(Said("text Mom on my way"))).askedToSend("On my way", "Mom", "Chat"))
    }

    private fun deleted(vararg said: String, title: String = "milk list") =
        OwnerWords(said.map { Said(it) }).askedToDelete("Notes") { name -> title.takeIf { words(it) == name } }

    @Test
    fun `finds the item the owner asked to delete`() {
        assertEquals("milk list", deleted("delete the milk list note"))
        assertEquals("milk list", deleted("delete my note called milk list, please"))
        assertEquals("milk list", deleted("remove milk list from Notes"))
    }

    @Test
    fun `does not delete what was not named`() {
        assertNull(deleted("delete the note"))
        assertNull(deleted("delete the last one"))
        assertNull(deleted("delete all notes"))
        assertNull(deleted("delete the milk list and the shopping list"))
        assertNull(deleted("don't delete the milk list"))
        assertNull(deleted("open the milk list"))
        assertNull(deleted("delete the milk list", "no wait"))
    }
}
