package dev.rainxchzed.mobiledive.voice

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

sealed interface CountdownEnd {
    data object Finished : CountdownEnd
    data object Cancelled : CountdownEnd

    // The owner said something else, and that has to be dealt with first.
    data class Interrupted(val said: Talk.Said) : CountdownEnd
}

// Counts down while listen reports what the owner says, and cancels when listen returns. The time stands still as long as the owner is talking.
suspend fun countDown(
    seconds: Int,
    onTick: (Int) -> Unit,
    listen: suspend ((Talk) -> Unit) -> Unit,
): CountdownEnd = coroutineScope {
    val end = CompletableDeferred<CountdownEnd>()
    val talking = MutableStateFlow(false)
    var expecting: Job? = null
    val listening = launch {
        listen { talk ->
            expecting?.cancel()
            when (talk) {
                // The words come a moment after the voice, and one of them may be stop.
                Talk.Started -> {
                    talking.value = true
                    expecting = launch {
                        delay(WORDS_MILLIS)
                        talking.value = false
                    }
                }
                is Talk.Hearing ->
                    if (SpokenCommand.objects(talk.text)) end.complete(CountdownEnd.Cancelled) else talking.value = !SpokenCommand.agrees(talk.text)
                is Talk.Said -> when {
                    SpokenCommand.objects(talk.text) -> end.complete(CountdownEnd.Cancelled)
                    SpokenCommand.agrees(talk.text) -> talking.value = false
                    else -> end.complete(CountdownEnd.Interrupted(talk))
                }
                Talk.Silence -> talking.value = false
            }
        }
        // Nobody could say stop any more.
        end.complete(CountdownEnd.Cancelled)
    }
    val counting = launch {
        for (left in seconds downTo 1) {
            onTick(left)
            delay(SECOND)
            talking.first { !it }
        }
        end.complete(CountdownEnd.Finished)
    }
    end.await().also {
        listening.cancel()
        counting.cancel()
    }
}

// Returns once the owner has given no sign for the limit, or after the longest time whatever they do.
suspend fun awaitQuiet(limit: Long, longest: Long, now: () -> Long, lastSign: () -> Long) {
    val start = now()
    while (true) {
        val left = minOf(maxOf(start, lastSign()) + limit, start + longest) - now()
        if (left <= 0) return
        delay(left)
    }
}

private const val SECOND = 1_000L
private const val WORDS_MILLIS = 1_500L
