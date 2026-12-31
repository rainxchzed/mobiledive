package dev.rainxchzed.mobiledive.agent

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentToolsTest {
    private fun parse(name: String, arguments: String = "{}") = AgentTools.parse(call(name, arguments))

    private fun valid(action: AgentAction) = AgentTools.Parsed.Valid(action)

    @Test
    fun `reads every tool`() {
        assertEquals(valid(AgentAction.Tap("n5")), parse("tap", """{"id":"n5"}"""))
        assertEquals(valid(AgentAction.LongPress("n5")), parse("long_press", """{"id":"n5"}"""))
        assertEquals(
            valid(AgentAction.Type("n2", "hi", submit = true)),
            parse("type", """{"id":"n2","text":"hi","submit":true}"""),
        )
        assertEquals(
            valid(AgentAction.Scroll("n3", ScrollDirection.DOWN)),
            parse("scroll", """{"id":"n3","direction":"down"}"""),
        )
        assertEquals(valid(AgentAction.Swipe(SwipeDirection.UP)), parse("swipe", """{"direction":"up"}"""))
        assertEquals(valid(AgentAction.Swipe(SwipeDirection.UP, "n3")), parse("swipe", """{"direction":"up","id":"n3"}"""))
        assertTrue(parse("swipe", """{"direction":"left"}""") is AgentTools.Parsed.Invalid)
        assertEquals(valid(AgentAction.Press(GlobalKey.NOTIFICATIONS)), parse("notifications"))
        assertEquals(valid(AgentAction.OpenApp("Clock")), parse("open_app", """{"name":"Clock"}"""))
        assertEquals(valid(AgentAction.Wait(800)), parse("wait", """{"ms":800}"""))
        assertEquals(valid(AgentAction.AskUser("Which?")), parse("ask_user", """{"question":"Which?"}"""))
        assertEquals(valid(AgentAction.EndConversation), parse("end_conversation"))
        assertEquals(valid(AgentAction.Done("Did it.")), parse("done", """{"summary":"Did it."}"""))
    }

    @Test
    fun `parses a call for every tool it offers`() {
        val arguments = """{"id":"n1","text":"a","submit":false,"direction":"up","name":"a","ms":1,"question":"a","summary":"a"}"""
        AgentTools.specs.forEach { assertTrue(it.name, parse(it.name, arguments) is AgentTools.Parsed.Valid) }
    }

    @Test
    fun `accepts sloppy ids`() {
        assertEquals(valid(AgentAction.Tap("n5")), parse("tap", """{"id":5}"""))
        assertEquals(valid(AgentAction.Tap("n5")), parse("tap", """{"id":"[n5]"}"""))
    }

    @Test
    fun `typing nothing is allowed because it clears a field`() {
        assertEquals(valid(AgentAction.Type("n1", "")), parse("type", """{"id":"n1","text":"","submit":false}"""))
    }

    @Test
    fun `every tool that acts takes an optional say`() {
        val speaking = setOf("ask_user", "done", "end_conversation")
        AgentTools.specs.filterNot { it.name in speaking }.forEach { tool ->
            assertTrue(tool.name, "say" in tool.parameters.getValue("properties").jsonObject)
            assertTrue(tool.name, tool.parameters.getValue("required").jsonArray.none { it.jsonPrimitive.content == "say" })
        }
        val spoken = parse("open_app", """{"name":"Clock","say":"Opening the clock"}""")
        assertEquals(AgentTools.Parsed.Valid(AgentAction.OpenApp("Clock"), "Opening the clock"), spoken)
    }

    @Test
    fun `only actions with a visible effect can end the task`() {
        val finishing = AgentTools.specs.filter { "final_summary" in it.parameters.getValue("properties").jsonObject }.map { it.name }
        assertEquals(listOf("tap", "home", "notifications", "open_app"), finishing)
        val last = parse("open_app", """{"name":"Clock","final_summary":"The clock is open"}""")
        assertEquals(AgentTools.Parsed.Valid(AgentAction.OpenApp("Clock"), finalSummary = "The clock is open"), last)
        assertEquals(valid(AgentAction.Type("n1", "hi")), parse("type", """{"id":"n1","text":"hi","final_summary":"I wrote it"}"""))
        assertEquals(valid(AgentAction.OpenApp("Clock")), parse("open_app", """{"name":"Clock","final_summary":"none"}"""))
    }

    // Claude Haiku 5.5 takes at most 24 of them in all strict tools together, and each one makes the schema heavier.
    @Test
    fun `the tools have few enough optional parameters`() {
        val optional = AgentTools.specs.sumOf { tool ->
            tool.parameters.getValue("properties").jsonObject.size - tool.parameters.getValue("required").jsonArray.size
        }
        assertTrue("$optional", optional <= 20)
    }

    @Test
    fun `rejects unknown tools and missing arguments`() {
        assertTrue(parse("click") is AgentTools.Parsed.Invalid)
        assertTrue(parse("tap") is AgentTools.Parsed.Invalid)
        assertTrue(parse("scroll", """{"id":"n1","direction":"sideways"}""") is AgentTools.Parsed.Invalid)
    }
}
