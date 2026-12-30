package dev.rainxchzed.mobiledive.agent

import dev.rainxchzed.mobiledive.data.InstalledApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppMatcherTest {
    private val apps = listOf("Settings", "Clock", "Komi Store", "Play Store", "Telegram", "Messages", "Камера", "Galaxy Store")
        .map { InstalledApp("com.example.${it.lowercase().replace(' ', '.')}", it) }

    private fun find(query: String) = AppMatcher.find(query, apps)?.label

    @Test
    fun `matches exact names in any case`() = assertEquals("Clock", find("clock"))

    @Test
    fun `ignores spaces and extra words`() {
        assertEquals("Komi Store", find("komistore"))
        assertEquals("Komi Store", find("the Komi Store app"))
    }

    @Test
    fun `forgives a small typo`() = assertEquals("Telegram", find("telegrm"))

    @Test
    fun `matches part of a name`() = assertEquals("Messages", find("message"))

    @Test
    fun `matches Cyrillic names`() = assertEquals("Камера", find("камера"))

    @Test
    fun `refuses unrelated names and offers the closest ones`() {
        assertNull(find("Photoshop"))
        assertTrue(AppMatcher.suggestions("store", apps).take(3).all { "Store" in it })
    }

    @Test
    fun `refuses an empty name`() = assertNull(find("  "))
}
