package dev.rainxchzed.mobiledive.agent

import dev.rainxchzed.mobiledive.llm.ToolCall
import dev.rainxchzed.mobiledive.llm.ToolSpec
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

object AgentTools {
    private const val ID = "Element id from the latest screen, such as n5"
    private const val SAY = "A few plain words to speak just before this runs, such as: Opening Telegram"
    private const val QUESTION =
        "Only when this sends, pays, buys, orders, transfers, deletes, installs, posts, subscribes to, confirms, closes everything, calls, joins, " +
            "shares, follows, blocks or logs out: " +
            "a short yes or no question for the owner, such as: Send it to Mom?"
    private const val FINAL_SUMMARY = "final_summary"
    private const val FINAL =
        "Leave this out on almost every action, because the task ends at once and you don't see the next screen. " +
            "Only when nothing of the goal is left after this action: one plain sentence in the language of the goal saying what is done, " +
            "such as: The clock is open"

    // Only actions whose effect the app can check. Back may just close the keyboard, and a scroll may not have reached the goal.
    private val finishing = setOf("tap", "home", "notifications", "open_app")

    // These speak in their own words.
    private val silent = setOf("ask_user", "done", "end_conversation")

    val specs: List<ToolSpec> = listOf(
        tool("tap", "Tap an element. Tapping a text inside a clickable item taps that item.") {
            string("id", ID)
            optionalString("confirm_question", QUESTION)
        },
        tool("long_press", "Press and hold an element, for example to open its context menu.") {
            string("id", ID)
            optionalString("confirm_question", QUESTION)
        },
        tool("type", "Replace the text of a field. Use it only on elements marked editable.") {
            string("id", ID)
            string("text", "The full text the field should contain")
            boolean("submit", "True to press Enter afterwards, for example to run a search. False otherwise.")
            optionalString("confirm_question", QUESTION)
        },
        tool("scroll", "Scroll a list or page to reveal more of it. Down shows what is below.") {
            string("id", ID)
            string("direction", "Where to look next", ScrollDirection.entries.map { it.name.lowercase() })
        },
        tool(
            "swipe",
            "Swipe a finger across the middle of the screen, or from one element. On the home screen, swiping up opens the list of all apps, " +
                "while scrolling only turns its pages. In the recent apps, swiping up on one app closes only that app. " +
                "To move through a list, use scroll instead.",
        ) {
            optionalString("id", "Element to start on, such as one app in the recent apps. Leave it out for the whole screen")
            string("direction", "Where the finger moves", SwipeDirection.entries.map { it.name.lowercase() })
        },
        tool("back", "Press the Back button."),
        tool("home", "Go to the home screen."),
        tool("recents", "Open the recent apps screen."),
        tool("notifications", "Open the notification shade. It also shows quick settings and the battery level."),
        tool("open_app", "Open an installed app by name. Prefer this to looking for its icon.") {
            string("name", "App name as the user would say it, such as Clock")
        },
        tool("wait", "Wait for something to load, then look again.") {
            integer("ms", "How long to wait, from 500 to 10000 milliseconds")
        },
        tool("ask_user", "Ask the user a question when only they can answer, or when they must type something private.") {
            string("question", "One short question")
        },
        tool("done", "Finish the task, whether it worked or not.") {
            string("summary", "One plain sentence saying what you did")
        },
        tool(
            "end_conversation",
            "Close the conversation with the owner. Only when they say goodbye to you or that they need nothing more, in any words. " +
                "Not when they only thank you, and not when the goodbye is part of a message to someone.",
        ),
    )

    sealed interface Parsed {
        data class Valid(
            val action: AgentAction,
            val say: String? = null,
            val question: String? = null,
            val finalSummary: String? = null,
        ) : Parsed

        data class Invalid(val reason: String) : Parsed
    }

    fun parse(call: ToolCall): Parsed {
        val args = call.arguments
        val action = when (call.name) {
            "tap" -> args.id()?.let(AgentAction::Tap)
            "long_press" -> args.id()?.let(AgentAction::LongPress)
            "type" -> args.id()?.let { id ->
                args.text("text")?.let { AgentAction.Type(id, it, args.text("submit").toBoolean()) }
            }
            "scroll" -> args.id()?.let { id ->
                val wanted = args.text("direction")
                ScrollDirection.entries.firstOrNull { it.name.equals(wanted, ignoreCase = true) }
                    ?.let { AgentAction.Scroll(id, it) }
            }
            "swipe" -> {
                val wanted = args.text("direction")
                SwipeDirection.entries.firstOrNull { it.name.equals(wanted, ignoreCase = true) }?.let { AgentAction.Swipe(it, args.id()) }
            }
            "back", "home", "recents", "notifications" -> AgentAction.Press(GlobalKey.valueOf(call.name.uppercase()))
            "open_app" -> args.required("name")?.let(AgentAction::OpenApp)
            "wait" -> AgentAction.Wait(args.text("ms")?.toDoubleOrNull()?.toLong() ?: DEFAULT_WAIT_MILLIS)
            "ask_user" -> args.required("question")?.let(AgentAction::AskUser)
            "done" -> args.required("summary")?.let(AgentAction::Done)
            "end_conversation" -> AgentAction.EndConversation
            else -> return Parsed.Invalid("There is no tool called ${call.name}")
        }
        if (action == null) return Parsed.Invalid("The arguments of ${call.name} were missing or wrong")
        // Some models fill every field, and "none" is not a sentence.
        val finalSummary = args.required(FINAL_SUMMARY)?.takeIf { call.name in finishing && ' ' in it }
        return Parsed.Valid(action, args.required("say"), args.required("confirm_question"), finalSummary)
    }

    private fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.required(key: String): String? = text(key)?.trim()?.ifEmpty { null }

    // Smaller models sometimes send 5 or [n5] for n5.
    private fun JsonObject.id(): String? = required("id")?.trim('[', ']', ' ')?.let {
        if (it.isNotEmpty() && it.all(Char::isDigit)) "n$it" else it
    }

    private class Parameters(val properties: JsonObjectBuilder) {
        val names = mutableListOf<String>()

        fun string(name: String, description: String, options: List<String>? = null) = add(name, "string", description, options)

        fun optionalString(name: String, description: String) {
            string(name, description)
            names -= name
        }

        fun boolean(name: String, description: String) = add(name, "boolean", description)

        fun integer(name: String, description: String) = add(name, "integer", description)

        private fun add(name: String, type: String, description: String, options: List<String>? = null) {
            names += name
            properties.putJsonObject(name) {
                put("type", type)
                put("description", description)
                options?.let { putJsonArray("enum") { it.forEach { option -> add(option) } } }
            }
        }
    }

    private fun tool(name: String, description: String, parameters: Parameters.() -> Unit = {}): ToolSpec {
        val names = mutableListOf<String>()
        val schema = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                names += Parameters(this).apply(parameters).apply {
                    if (name !in silent) optionalString("say", SAY)
                    if (name in finishing) optionalString(FINAL_SUMMARY, FINAL)
                }.names
            }
            putJsonArray("required") { names.forEach { add(it) } }
            put("additionalProperties", false)
        }
        return ToolSpec(name, description, schema)
    }

    private const val DEFAULT_WAIT_MILLIS = 1_000L
}
