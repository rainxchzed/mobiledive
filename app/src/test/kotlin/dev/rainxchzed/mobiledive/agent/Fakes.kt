package dev.rainxchzed.mobiledive.agent

import dev.rainxchzed.mobiledive.accessibility.Bounds
import dev.rainxchzed.mobiledive.accessibility.ScreenSerializer
import dev.rainxchzed.mobiledive.accessibility.ScreenSnapshot
import dev.rainxchzed.mobiledive.accessibility.UiNode
import dev.rainxchzed.mobiledive.data.InstalledApp
import dev.rainxchzed.mobiledive.llm.LlmClient
import dev.rainxchzed.mobiledive.llm.LlmReply
import dev.rainxchzed.mobiledive.llm.LlmRequest
import dev.rainxchzed.mobiledive.llm.LlmResult
import dev.rainxchzed.mobiledive.llm.TokenUsage
import dev.rainxchzed.mobiledive.llm.ToolCall
import dev.rainxchzed.mobiledive.safety.Confirmation
import dev.rainxchzed.mobiledive.safety.Decision
import dev.rainxchzed.mobiledive.safety.OwnerWords
import dev.rainxchzed.mobiledive.safety.PhoneFacts
import dev.rainxchzed.mobiledive.safety.SafetyGuard
import dev.rainxchzed.mobiledive.safety.SafetyRules
import dev.rainxchzed.mobiledive.safety.Said
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

fun screen(vararg nodes: UiNode, packageName: String = "com.example", title: String? = null): ScreenSnapshot {
    val root = UiNode(className = "android.view.ViewGroup", children = nodes.toList())
    val serialized = ScreenSerializer.serialize(packageName, "Example", root)
    return ScreenSnapshot(packageName, "Example", 1, title, root, serialized.text, serialized.nodes)
}

fun button(text: String) = UiNode(className = "android.widget.Button", text = text, clickable = true)

val phoneFacts =
    PhoneFacts("dev.rainxchzed.mobiledive", "Mobiledive", setOf("com.android.settings"), setOf("Accessibility", "Security"))

fun guard(rules: SafetyRules = SafetyRules(), said: List<Said> = emptyList(), before: List<Said> = emptyList()) =
    SafetyGuard(rules, phoneFacts) { OwnerWords(said, before) }

// A chat with the name at the top, its messages in a list, a text field and a send button. The status is built as in Telegram.
fun chat(
    name: String,
    typed: String?,
    message: String = "See you soon",
    send: String = "Send",
    status: String? = null,
    older: List<String> = emptyList(),
): ScreenSnapshot {
    val root = UiNode(
        className = "android.view.ViewGroup",
        bounds = Bounds(0, 0, 1080, 2000),
        children = listOfNotNull(
            UiNode(className = "android.widget.TextView", text = name, bounds = Bounds(0, 100, 1080, 200)),
            status?.let {
                UiNode(
                    className = "android.widget.FrameLayout",
                    description = "$name\n$it",
                    clickable = true,
                    bounds = Bounds(0, 200, 1080, 250),
                    children = listOf(UiNode(className = "android.widget.TextView", text = it, bounds = Bounds(0, 200, 1080, 250))),
                )
            },
            UiNode(
                className = "androidx.recyclerview.widget.RecyclerView",
                bounds = Bounds(0, 200, 1080, 1800),
                children = (older + message).map { UiNode(className = "android.widget.TextView", text = it, bounds = Bounds(0, 200, 1080, 300)) },
            ),
            UiNode(className = "android.widget.EditText", text = typed, hint = "Message", editable = true, bounds = Bounds(0, 1800, 900, 1900)),
            UiNode(className = "android.widget.Button", text = send, clickable = true, bounds = Bounds(900, 1800, 1080, 1900)),
        ),
    )
    val serialized = ScreenSerializer.serialize("com.example.chat", "Chat", root)
    return ScreenSnapshot("com.example.chat", "Chat", 1, null, root, serialized.text, serialized.nodes)
}

fun ScreenSnapshot.idOf(label: String): String = nodes.entries.first { it.value.label == label }.key

fun call(name: String, arguments: String = "{}") = ToolCall(name, Json.parseToJsonElement(arguments).jsonObject)

fun reply(name: String, arguments: String = "{}") =
    LlmResult.Success(LlmReply(call(name, arguments), text = null, usage = TokenUsage(100, 10)))

class FakePhone(private val screens: MutableList<ScreenSnapshot>) : Phone {
    val performed = mutableListOf<AgentAction>()
    val gestures = mutableListOf<Boolean>()
    var result: ActionResult = ActionResult.Ok()

    // Holds up the first look at the screen after an action.
    var nextScreenAfter: CompletableDeferred<Unit>? = null

    override suspend fun readScreen(): ScreenSnapshot {
        if (performed.isNotEmpty()) nextScreenAfter?.await()
        return if (screens.size > 1) screens.removeAt(0) else screens.single()
    }

    fun show(screen: ScreenSnapshot) {
        screens.clear()
        screens += screen
    }

    var blockedUntil: CompletableDeferred<Unit>? = null
    var apps = listOf(InstalledApp("com.example.mybank", "My Bank"), InstalledApp("com.example.clock", "Clock"))

    override suspend fun findApp(name: String): InstalledApp? = AppMatcher.find(name, apps)

    var onPerform: () -> Unit = {}

    // How many Back presses it takes until nothing covers the screen any more.
    var covers = 0

    override suspend fun isCovered(): Boolean = covers > 0

    override suspend fun perform(action: AgentAction, screen: ScreenSnapshot, preferGesture: Boolean): ActionResult {
        performed += action
        if (action == AgentAction.Press(GlobalKey.BACK) && covers > 0) covers--
        onPerform()
        blockedUntil?.await()
        gestures += preferGesture
        return result
    }
}

class ScriptedLlm(vararg replies: LlmResult) : LlmClient {
    private val queue = replies.toMutableList()
    var onRequest: suspend (Int) -> Unit = {}
    val requests = mutableListOf<LlmRequest>()

    override suspend fun next(request: LlmRequest): LlmResult {
        requests += request
        onRequest(requests.size)
        return if (queue.size > 1) queue.removeAt(0) else queue.single()
    }
}

class FakeHost : AgentHost {
    val statuses = mutableListOf<AgentStatus>()
    val steps = mutableListOf<String>()
    var usage = TokenUsage()
    val said = mutableListOf<String>()
    var answer = "blue"
    var decision = Decision.ALLOWED
    var words: String? = null
    val confirmations = mutableListOf<Confirmation>()
    val paused = MutableStateFlow(false)
    override val corrections = MutableStateFlow(emptyList<String>())

    override suspend fun awaitResumed(): Boolean = paused.value.also { paused.first { !it } }

    override fun onSay(text: String) {
        said += text
    }

    override fun onStatus(status: AgentStatus) {
        statuses += status
    }

    override fun onUsage(usage: TokenUsage) {
        this.usage += usage
    }

    override fun onStep(entry: String) {
        steps += entry
    }

    var tokensLeft = Int.MAX_VALUE
    val limits = mutableListOf<Limit>()
    var goOn = false

    override fun outOfTokens(): Boolean = usage.total >= tokensLeft

    override suspend fun keepGoing(limit: Limit): Boolean {
        limits += limit
        if (goOn && limit == Limit.Tokens) tokensLeft = Int.MAX_VALUE
        return goOn
    }

    val handsOn = mutableListOf<Boolean>()

    override suspend fun ask(question: String, handsOn: Boolean): String {
        this.handsOn += handsOn
        return answer
    }

    override suspend fun confirm(confirmation: Confirmation): Answer {
        confirmations += confirmation
        return Answer(decision, words)
    }
}
