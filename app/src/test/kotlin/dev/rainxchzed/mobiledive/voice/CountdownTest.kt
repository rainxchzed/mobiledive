package dev.rainxchzed.mobiledive.voice

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CountdownTest {
    private lateinit var hear: (Talk) -> Unit
    private val ticks = mutableListOf<Int>()

    private fun TestScope.countDown() = async {
        countDown(5, { ticks += it }) {
            hear = it
            awaitCancellation()
        }
    }.also { runCurrent() }

    @Test
    fun `runs out after five seconds`() = runTest {
        assertEquals(CountdownEnd.Finished, countDown().await())
        assertEquals(listOf(5, 4, 3, 2, 1), ticks)
        assertEquals(5_000L, currentTime)
    }

    @Test
    fun `stop cancels before the sentence is even over`() = runTest {
        val end = countDown()
        advanceTimeBy(4_900)
        hear(Talk.Hearing("stop"))
        assertEquals(CountdownEnd.Cancelled, end.await())
        assertEquals(4_900L, currentTime)
    }

    @Test
    fun `stands still while the owner talks and ends when they said something else`() = runTest {
        val end = countDown()
        advanceTimeBy(2_500)
        hear(Talk.Hearing("make it"))
        advanceTimeBy(20_000)
        runCurrent()
        assertFalse(end.isCompleted)
        val said = Talk.Said("make it running late")
        hear(said)
        assertEquals(CountdownEnd.Interrupted(said), end.await())
    }

    @Test
    fun `noise and agreement only let it go on`() = runTest {
        val end = countDown()
        hear(Talk.Hearing("mm"))
        advanceTimeBy(3_000)
        hear(Talk.Silence)
        hear(Talk.Said("yes"))
        assertEquals(CountdownEnd.Finished, end.await())
        assertEquals(7_000L, currentTime)
    }

    @Test
    fun `a voice stops the clock until its words arrive, but noise only for a moment`() = runTest {
        val end = countDown()
        advanceTimeBy(4_900)
        hear(Talk.Started)
        advanceTimeBy(700)
        hear(Talk.Hearing("wait"))
        assertEquals(CountdownEnd.Cancelled, end.await())

        val noisy = countDown()
        hear(Talk.Started)
        assertEquals(CountdownEnd.Finished, noisy.await())
        assertEquals(5_600L + 5_500L, currentTime)
    }

    @Test
    fun `is cancelled when the phone can no longer hear a stop`() = runTest {
        assertEquals(CountdownEnd.Cancelled, countDown(5, {}) { })
        assertEquals(0L, currentTime)
    }
}
