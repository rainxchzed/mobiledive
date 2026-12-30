package dev.rainxchzed.mobiledive.agent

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
import dev.rainxchzed.mobiledive.safety.PhoneFacts
import dev.rainxchzed.mobiledive.safety.SafetyGuard
import dev.rainxchzed.mobiledive.safety.SafetyRules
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

fun guard(rules: SafetyRules = SafetyRules()) = SafetyGuard(
    rules,
    PhoneFacts("dev.rainxchzed.mobiledive", "Mobiledive", setOf("com.android.settings"), setOf("Accessibility", "Security")),
)

fun call(name: String, arguments: String = "{}") = ToolCall(name, Json.parseToJsonElement(arguments).jsonObject)

fun reply(name: String, arguments: String = "{}") =
    LlmResult.Success(LlmReply(call(name, arguments), text = null, usage = TokenUsage(100, 10)))

class FakePhone(private val screens: MutableList<ScreenSnapshot>) : Phone {
    val performed = mutableListOf<AgentAction>()
    val gestures = mutableListOf<Boolean>()
    var result: ActionResult = ActionResult.Ok()

    override suspend fun readScreen(): ScreenSnapshot =
        if (screens.size > 1) screens.removeAt(0) else screens.single()

    var blockedUntil: CompletableDeferred<Unit>? = null
    var apps = listOf(InstalledApp("com.example.mybank", "My Bank"), InstalledApp("com.example.clock", "Clock"))

    override suspend fun findApp(name: String): InstalledApp? = AppMatcher.find(name, apps)

    override suspend fun perform(action: AgentAction, screen: ScreenSnapshot, preferGesture: Boolean): ActionResult {
        performed += action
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

    override suspend fun ask(question: String): String = answer

    override suspend fun confirm(confirmation: Confirmation): Decision {
        confirmations += confirmation
        return decision
    }
}
