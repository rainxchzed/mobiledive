package dev.rainxchzed.mobiledive.voice

import dev.rainxchzed.mobiledive.safety.words

// Short phrases that steer the conversation itself and never go to the model.
object SpokenCommand {
    private val bye = setOf("bye", "goodbye", "пока")
    private val aroundBye = setOf("ok", "okay", "thanks", "thank", "you", "good", "alright", "спасибо", "всё", "все")
    private val stop = setOf("stop", "cancel", "стоп", "отмена", "отмени")
    private val aroundStop = setOf("it", "that", "this", "the", "task", "now", "please", "everything")
    private val objections = stop + setOf("no", "nope", "not", "don", "dont", "wait", "нет", "не", "подожди")
    private val agreement = setOf("yes", "yeah", "yep", "ok", "okay", "sure", "go", "ahead", "send", "do", "it", "please", "да")

    fun isBye(text: String): Boolean = words(text).let { said ->
        said.isNotEmpty() && said.last() in bye && said.all { it in bye || it in aroundBye }
    }

    fun isStop(text: String): Boolean = words(text).let { said ->
        said.isNotEmpty() && said.first() in stop && said.drop(1).all { it in stop || it in aroundStop }
    }

    // During a countdown one such word anywhere is enough.
    fun objects(text: String): Boolean = words(text).any { it in objections }

    fun agrees(text: String): Boolean = words(text).let { said -> said.isNotEmpty() && said.all { it in agreement } }
}
