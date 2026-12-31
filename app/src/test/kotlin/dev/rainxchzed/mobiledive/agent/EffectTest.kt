package dev.rainxchzed.mobiledive.agent

import dev.rainxchzed.mobiledive.accessibility.Bounds
import dev.rainxchzed.mobiledive.accessibility.ScreenSnapshot
import dev.rainxchzed.mobiledive.accessibility.UiNode
import dev.rainxchzed.mobiledive.data.InstalledApp
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EffectTest {
    private fun at(top: Int) = Bounds(0, top, 1080, top + 100)

    private fun text(text: String, top: Int = 100) = UiNode(className = "android.widget.TextView", text = text, bounds = at(top))

    private fun row(name: String, note: String? = null, on: Boolean? = null, top: Int = 500, selected: Boolean = false) = UiNode(
        className = "android.widget.LinearLayout",
        clickable = true,
        selected = selected,
        bounds = at(top),
        children = listOfNotNull(
            text(name, top),
            note?.let { text(it, top + 50) },
            on?.let { UiNode(className = "android.widget.Switch", checkable = true, checked = it, bounds = at(top)) },
        ),
    )

    private fun tapped(name: String, before: ScreenSnapshot, after: ScreenSnapshot, inSettings: Boolean = false): Boolean {
        val id = before.nodes.entries.first { (_, node) -> node.clickable && node.descendants().any { it.label == name } }.key
        return showsEffect(AgentAction.Tap(id), before, after, null, inSettings)
    }

    @Test
    fun `a switch that flipped shows that the tap worked`() {
        fun alarms(bluetooth: Boolean, seven: Boolean, eight: Boolean) =
            screen(row("Bluetooth", on = bluetooth, top = 200), row("7:00", on = seven, top = 300), row("8:00", on = eight, top = 400))
        val off = alarms(bluetooth = false, seven = false, eight = false)
        assertTrue(tapped("Bluetooth", off, alarms(bluetooth = true, seven = false, eight = false)))
        assertTrue(tapped("7:00", off, alarms(bluetooth = false, seven = true, eight = false)))
        assertFalse(tapped("7:00", off, alarms(bluetooth = false, seven = false, eight = true)))
        assertFalse(tapped("Bluetooth", off, off))
        // Another alarm for the same time that was on before.
        val twice = screen(row("7:00", on = false, top = 300), row("7:00", on = true, top = 400))
        assertFalse(tapped("7:00", twice, twice))
    }

    @Test
    fun `a switch named only On or Off is known by its row`() {
        fun page(on: Boolean) = screen(
            UiNode(
                className = "android.widget.LinearLayout",
                clickable = true,
                children = listOf(
                    text("Bluetooth"),
                    UiNode(className = "android.widget.Switch", text = if (on) "On" else "Off", clickable = true, checkable = true, checked = on),
                ),
            ),
        )
        val off = page(on = false)
        val switch = AgentAction.Tap(off.idOf("Off"))
        assertTrue(showsEffect(switch, off, page(on = true), null, inSettings = false))
        assertFalse(showsEffect(switch, off, off, null, inSettings = false))
        assertFalse(showsEffect(switch, off, screen(text("Bluetooth"), text("Turning on")), null, inSettings = false))
    }

    @Test
    fun `opening the page of a setting does not turn it on`() {
        val page = screen(text("Dark theme"), row("Use dark theme", on = false))
        assertFalse(tapped("Dark theme", screen(row("Dark theme", "Off", on = false)), page))
        assertFalse(tapped("Dark theme", screen(row("Dark theme", "Off")), page))
        assertFalse(tapped("Dark theme", screen(row("Dark theme", "Off", on = true)), page))
        // Still on after "turn off location".
        assertFalse(tapped("Location", screen(row("Location", "On")), screen(text("Location"), row("Use location", on = true))))
        // Needs one more press.
        val button = screen(text("Do not disturb"), button("Turn on now"))
        assertFalse(tapped("Do not disturb", screen(row("Do not disturb", "Off")), button, inSettings = true))
        // A search result that leads to the list with the switch.
        assertFalse(tapped("Dark theme", screen(row("Dark theme", "Display")), screen(text("Display"), row("Dark theme", on = false, top = 700))))
    }

    @Test
    fun `a page named like the row that opened it shows it too, and any other page does not`() {
        val chats = screen(row("Mom", "See you at 5"), row("Dad", "Fine", top = 700))
        assertTrue(tapped("Mom", chats, screen(text("Mom"), text("last seen at 12:30", 150), text("See you at 5", 900))))
        assertTrue(tapped("Mom", chats, screen(row("Mom", "online", top = 100), text("See you at 5", 900))))
        assertFalse(tapped("Mom", chats, screen(text("Dad"), text("Fine", 900))))
        assertFalse(tapped("Mom", chats, screen(text("Log in to go on"), button("Log in"))))
        assertFalse(tapped("Mom", chats, screen(row("Mom", "See you at 5", top = 700), row("Dad", "On my way"))))
    }

    @Test
    fun `a row that only changes, a tab and a search box prove nothing`() {
        assertFalse(tapped("Report", screen(row("Report", "2 MB")), screen(row("Report", "Downloading"))))
        val signIn = screen(row("Orders", selected = true), text("Sign in to see your orders"))
        assertFalse(tapped("Orders", screen(row("Orders"), text("Home")), signIn))
        val box = UiNode(className = "android.widget.EditText", text = "Central Park", editable = true, bounds = at(100))
        val toolbar = UiNode(className = "android.view.ViewGroup", bounds = at(90), children = listOf(box))
        val plain = UiNode(className = "android.widget.TextView", text = "Central Park", viewId = "com.example:id/search_query", bounds = at(100))
        for (search in listOf(box, toolbar, plain)) {
            assertFalse(tapped("Central Park", screen(row("Central Park", "New York")), screen(search, text("No connection", 900))))
        }
    }

    @Test
    fun `numbers that change by themselves show nothing`() {
        val playing = screen(row("My song", "1:23"), button("Next"))
        val later = screen(row("My song", "1:25"), button("Next"))
        assertFalse(tapped("My song", playing, later))
        assertFalse(showsEffect(AgentAction.Press(GlobalKey.HOME), playing, later, null, inSettings = false))
        assertTrue(showsEffect(AgentAction.Press(GlobalKey.HOME), playing, screen(button("Clock")), null, inSettings = false))
    }

    @Test
    fun `an app counts as open only when it is in front and is the one that was named`() {
        val clock = InstalledApp("com.example.clock", "Clock")
        val home = screen(button("Clock"))
        val open = screen(button("Alarm"), packageName = "com.example.clock")
        assertTrue(showsEffect(AgentAction.OpenApp("clock"), home, open, clock, inSettings = false))
        assertTrue(showsEffect(AgentAction.OpenApp("Clock"), open, open, clock, inSettings = false))
        assertFalse(showsEffect(AgentAction.OpenApp("Clock"), home, screen(button("Allow"), packageName = "com.example.permissions"), clock, inSettings = false))
        assertFalse(showsEffect(AgentAction.OpenApp("Block"), home, open, clock, inSettings = false))
        assertFalse(showsEffect(AgentAction.OpenApp("Clock"), home, open, null, inSettings = false))
    }

    @Test
    fun `typing and scrolling never show whether the goal is reached`() {
        val field = screen(UiNode(className = "android.widget.EditText", hint = "Search", editable = true))
        assertFalse(showsEffect(AgentAction.Type("n1", "cats", submit = true), field, screen(text("Results for cats")), null, inSettings = false))
        assertFalse(showsEffect(AgentAction.Scroll("n1", ScrollDirection.DOWN), field, screen(text("Results for cats")), null, inSettings = false))
    }
}
