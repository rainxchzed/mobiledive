package dev.rainxchzed.mobiledev.agent

import dev.rainxchzed.mobiledev.accessibility.ScreenSerializer
import dev.rainxchzed.mobiledev.accessibility.ScreenSnapshot
import dev.rainxchzed.mobiledev.accessibility.UiNode
import dev.rainxchzed.mobiledev.llm.LlmClient
import dev.rainxchzed.mobiledev.llm.LlmReply
import dev.rainxchzed.mobiledev.llm.LlmRequest
import dev.rainxchzed.mobiledev.llm.LlmResult
import dev.rainxchzed.mobiledev.llm.TokenUsage
import dev.rainxchzed.mobiledev.llm.ToolCall
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

fun screen(vararg nodes: UiNode, packageName: String = "com.example", title: String? = null): ScreenSnapshot {
    val root = UiNode(className = "android.view.ViewGroup", children = nodes.toList())
    val serialized = ScreenSerializer.serialize(packageName, "Example", root)
    return ScreenSnapshot(packageName, "Example", 1, title, root, serialized.text, serialized.nodes)
}

fun button(text: String) = UiNode(className = "android.widget.Button", text = text, clickable = true)

fun call(name: String, arguments: String = "{}") = ToolCall(name, Json.parseToJsonElement(arguments).jsonObject)

fun reply(name: String, arguments: String = "{}") =
    LlmResult.Success(LlmReply(call(name, arguments), text = null, usage = TokenUsage(100, 10)))

class FakePhone(private val screens: MutableList<ScreenSnapshot>) : Phone {
    val performed = mutableListOf<AgentAction>()
    val gestures = mutableListOf<Boolean>()
    var result: ActionResult = ActionResult.Ok()

    override suspend fun readScreen(): ScreenSnapshot =
        if (screens.size > 1) screens.removeAt(0) else screens.single()

    override suspend fun perform(action: AgentAction, screen: ScreenSnapshot, preferGesture: Boolean): ActionResult {
        performed += action
        gestures += preferGesture
        return result
    }
}

class ScriptedLlm(vararg replies: LlmResult) : LlmClient {
    private val queue = replies.toMutableList()
    val requests = mutableListOf<LlmRequest>()

    override suspend fun next(request: LlmRequest): LlmResult {
        requests += request
        return if (queue.size > 1) queue.removeAt(0) else queue.single()
    }
}

class FakeHost : AgentHost {
    val statuses = mutableListOf<AgentStatus>()
    val steps = mutableListOf<String>()
    var usage = TokenUsage()
    var answer = "blue"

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
}
