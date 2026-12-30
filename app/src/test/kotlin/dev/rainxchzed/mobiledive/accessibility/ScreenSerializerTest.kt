package dev.rainxchzed.mobiledive.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenSerializerTest {
    private fun serialize(root: UiNode?, maxChars: Int = ScreenSerializer.MAX_CHARS) =
        ScreenSerializer.serialize("com.example", "Example", root, maxChars)

    private fun lines(root: UiNode) = serialize(root).text.lines()

    private fun group(vararg children: UiNode) = UiNode(className = "android.view.ViewGroup", children = children.toList())

    @Test
    fun `starts with the app label and package`() {
        assertEquals("App: Example (com.example)", lines(group(UiNode(text = "Hi"))).first())
    }

    @Test
    fun `says what the Enter key does in a field`() {
        val field = UiNode(className = "android.widget.EditText", hint = "Name", editable = true, enter = EnterKey.SEARCH)
        assertEquals(listOf("n1 field \"Name\" enter=search editable"), lines(group(field)).drop(1))
    }

    @Test
    fun `gives one line per kept node with id, role, label and flags`() {
        val root = group(
            UiNode(className = "android.widget.Button", text = "Save", clickable = true),
            UiNode(className = "android.widget.TextView", text = "Title"),
        )
        assertEquals(listOf("n1 button \"Save\" clickable", "n2 text \"Title\""), lines(root).drop(1))
    }

    @Test
    fun `drops invisible, empty and silent nodes but keeps their useful children`() {
        val root = group(
            UiNode(text = "Hidden", visible = false),
            UiNode(text = "Zero size", bounds = Bounds(5, 5, 5, 5)),
            group(UiNode(className = "android.widget.TextView", text = "Kept")),
        )
        assertEquals(listOf("n1 text \"Kept\""), lines(root).drop(1))
    }

    @Test
    fun `keeps an unlabelled clickable container and indents its text`() {
        val root = UiNode(
            className = "android.widget.LinearLayout",
            clickable = true,
            children = listOf(UiNode(className = "android.widget.TextView", text = "Display")),
        )
        assertEquals(listOf("n1 item clickable", " n2 text \"Display\""), lines(root).drop(1))
    }

    @Test
    fun `skips a text that only repeats the item around it`() {
        val root = UiNode(description = "Alarm", clickable = true, children = listOf(group(UiNode(text = "Alarm"))))
        assertEquals(listOf("n1 item \"Alarm\" clickable"), lines(root).drop(1))
    }

    @Test
    fun `falls back to the description, then the hint`() {
        val root = group(
            UiNode(className = "android.widget.ImageButton", description = "Send", clickable = true),
            UiNode(className = "android.widget.EditText", hint = "Search", editable = true, clickable = true),
        )
        assertEquals(listOf("n1 button \"Send\" clickable", "n2 field \"Search\" editable"), lines(root).drop(1))
    }

    @Test
    fun `shows the hint next to typed text`() {
        val field = UiNode(className = "android.widget.EditText", text = "Ann", hint = "Name", editable = true)
        assertEquals("n1 field \"Ann\" hint=\"Name\" editable", lines(field)[1])
    }

    @Test
    fun `names a silent icon button by its view id`() {
        val icon = UiNode(className = "android.widget.ImageView", viewId = "com.example:id/send_button", clickable = true)
        assertEquals("n1 button id=\"send button\" clickable", lines(icon)[1])
    }

    @Test
    fun `cuts labels to 80 characters on one line`() {
        val label = lines(UiNode(text = "a\n\"b\"  " + "x".repeat(200)))[1].substringAfter('"').substringBeforeLast('"')
        assertEquals(80, label.length)
        assertTrue(label.startsWith("a 'b' x"))
        assertTrue(label.endsWith("…"))
    }

    @Test
    fun `reports check state, selection and disabled`() {
        val root = group(
            UiNode(className = "android.widget.Switch", text = "Wi-Fi", checkable = true, checked = true, clickable = true),
            UiNode(className = "android.widget.CheckBox", text = "Agree", checkable = true, enabled = false),
        )
        assertEquals(
            listOf("n1 switch \"Wi-Fi\" clickable checked", "n2 checkbox \"Agree\" unchecked disabled"),
            lines(root).drop(1),
        )
    }

    @Test
    fun `never prints the text of a password field`() {
        val field = UiNode(className = "android.widget.EditText", text = "hunter2", editable = true, password = true)
        val text = serialize(field).text
        assertFalse(text.contains("hunter2"))
        assertTrue(text.contains("n1 field editable password"))
    }

    @Test
    fun `stays under the cap and says how much is missing`() {
        val many = List(500) { UiNode(className = "android.widget.TextView", text = "Row number $it with some text") }
        val screen = serialize(group(*many.toTypedArray()))
        assertTrue(screen.text.length <= ScreenSerializer.MAX_CHARS)
        assertEquals("(${500 - screen.nodes.size} more elements not shown)", screen.text.lines().last())
        assertNull(screen.nodes["n${screen.nodes.size + 1}"])
    }

    @Test
    fun `maps every printed id to its node`() {
        val button = UiNode(className = "android.widget.Button", text = "Go", clickable = true)
        assertSame(button, serialize(group(UiNode(text = "Before"), button)).nodes["n2"])
    }

    @Test
    fun `says so when there is nothing to read`() {
        assertEquals("App: Example (com.example)\n(nothing readable on this screen)", serialize(null).text)
    }
}
