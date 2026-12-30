package dev.rainxchzed.mobiledive.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BaseUrlTest {
    @Test
    fun `accepts https and trims what people paste`() {
        assertEquals("https://openrouter.ai/api/v1", BaseUrl.normalize(" https://openrouter.ai/api/v1/ "))
        assertEquals("https://api.deepseek.com", BaseUrl.normalize("https://api.deepseek.com/chat/completions"))
    }

    @Test
    fun `accepts http on the phone itself and the local network`() {
        listOf("http://localhost:1234/v1", "http://127.0.0.1:8080", "http://192.168.1.20:11434/v1", "http://10.0.0.2", "http://studio.local:1234")
            .forEach { assertEquals(it, BaseUrl.normalize(it)) }
    }

    @Test
    fun `refuses to send a key unencrypted across the internet`() {
        listOf("http://api.example.com/v1", "http://8.8.8.8/v1", "http://192.168.1.20.evil.com", "http://172.32.0.1")
            .forEach { assertNull(it, BaseUrl.normalize(it)) }
    }

    @Test
    fun `refuses addresses it cannot use`() {
        listOf("", "openrouter.ai/api/v1", "ftp://example.com", "https://", "http://localhost@evil.com/v1")
            .forEach { assertNull(it, BaseUrl.normalize(it)) }
    }

    @Test
    fun `knows OpenRouter in any spelling, and nothing that only looks like it`() {
        listOf("https://openrouter.ai/api/v1", "https://OpenRouter.ai/api/v1/", "https://eu.openrouter.ai/api/v1").forEach { assertTrue(it, BaseUrl.isOpenRouter(it)) }
        listOf("", "https://notopenrouter.ai/api/v1", "https://openrouter.ai.example.com", "https://example.com/openrouter.ai")
            .forEach { assertFalse(it, BaseUrl.isOpenRouter(it)) }
    }

    @Test
    fun `tells the phone itself from the network around it`() {
        assertTrue(BaseUrl.isLocalNetwork("192.168.0.4"))
        assertFalse(BaseUrl.isLocalNetwork("127.0.0.1"))
        assertTrue(BaseUrl.isLoopback("localhost"))
    }
}
