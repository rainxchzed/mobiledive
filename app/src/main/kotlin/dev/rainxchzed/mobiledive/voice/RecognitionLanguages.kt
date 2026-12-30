package dev.rainxchzed.mobiledive.voice

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

class RecognitionLanguages(private val context: Context) {
    // Language tags the speech recognizer reports, or an empty list when it doesn't answer.
    suspend fun supported(): List<String> = withTimeoutOrNull(ANSWER_MILLIS) { ask() }.orEmpty()

    private suspend fun ask(): List<String>? = suspendCancellableCoroutine { continuation ->
        val question = RecognizerIntent.getVoiceDetailsIntent(context) ?: Intent(RecognizerIntent.ACTION_GET_LANGUAGE_DETAILS)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val details: Bundle? = getResultExtras(false)
                continuation.resume(details?.getStringArrayList(RecognizerIntent.EXTRA_SUPPORTED_LANGUAGES))
            }
        }
        context.sendOrderedBroadcast(question, null, receiver, null, Activity.RESULT_OK, null, null)
    }

    private companion object {
        const val ANSWER_MILLIS = 2_000L
    }
}
