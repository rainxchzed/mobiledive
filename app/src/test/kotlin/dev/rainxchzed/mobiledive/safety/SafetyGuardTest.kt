package dev.rainxchzed.mobiledive.safety

import dev.rainxchzed.mobiledive.accessibility.EnterKey
import dev.rainxchzed.mobiledive.accessibility.ScreenSnapshot
import dev.rainxchzed.mobiledive.accessibility.UiNode
import dev.rainxchzed.mobiledive.agent.AgentAction
import dev.rainxchzed.mobiledive.agent.GlobalKey
import dev.rainxchzed.mobiledive.agent.ScrollDirection
import dev.rainxchzed.mobiledive.agent.SwipeDirection
import dev.rainxchzed.mobiledive.agent.button
import dev.rainxchzed.mobiledive.agent.guard
import dev.rainxchzed.mobiledive.agent.screen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyGuardTest {
    private val guard = guard()

    private fun text(text: String) = UiNode(className = "android.widget.TextView", text = text)

    private fun row(vararg labels: String) =
        UiNode(className = "android.widget.LinearLayout", clickable = true, children = labels.map(::text))

    private fun field(hint: String? = null, password: Boolean = false) =
        UiNode(className = "android.widget.EditText", hint = hint, editable = true, clickable = true, password = password)

    private fun tap(node: UiNode, question: String? = null, id: String = "n1") = guard.check(AgentAction.Tap(id), screen(node), question)

    private fun confirmation(verdict: Verdict) = (verdict as Verdict.Confirm).confirmation

    private fun settings(vararg nodes: UiNode, title: String? = null) = screen(*nodes, packageName = "com.android.settings", title = title)

    private fun assertHidden(screen: ScreenSnapshot, vararg secrets: String) {
        val seen = guard.visible(screen)
        assertTrue(seen.hidden)
        assertTrue(seen.nodes.isEmpty())
        secrets.forEach { assertFalse(it, it in seen.text) }
    }

    @Test
    fun `asks before a risky tap and lets others through`() {
        assertEquals("Tap \"Send\" in Example?", confirmation(tap(button("Send"))).question)
        assertEquals(Verdict.Allow, tap(button("Display")))
        assertTrue(tap(UiNode(className = "android.widget.ImageButton", description = "Удалить", clickable = true)) is Verdict.Confirm)
        val hold = guard.check(AgentAction.LongPress("n1"), screen(button("Pay")), null)
        assertTrue(hold is Verdict.Confirm)
    }

    @Test
    fun `asks the model's question only when it says what the button says`() {
        val honest = confirmation(tap(button("Send"), "Send it to Mom?"))
        assertEquals("Send it to Mom?", honest.question)
        assertEquals("Tap \"Send\" in Example", honest.fact)
        assertEquals("Tap \"Delete\" in Example?", confirmation(tap(button("Delete"), "Open the photo?")).question)
        assertEquals("Tap \"Delete\" in Example?", confirmation(tap(button("Delete"), "Send it to Mom?")).question)
        assertEquals("Tap \"Send\" in Example?", confirmation(tap(button("Send"), "Send " + "x".repeat(200))).question)
    }

    @Test
    fun `looks at the whole button and at ids of unlabelled icons`() {
        assertTrue(tap(row("Buy", "$4.99")) is Verdict.Confirm)
        assertTrue(tap(row("Buy", "$4.99"), id = "n3") is Verdict.Confirm)
        assertTrue(tap(UiNode(className = "android.widget.ImageView", viewId = "a:id/btnSend", clickable = true)) is Verdict.Confirm)
        assertTrue(tap(UiNode(className = "android.widget.ImageView", viewId = "a:id/send_button", clickable = true)) is Verdict.Confirm)
        assertEquals(Verdict.Allow, tap(row("Mom", "Please send me the photos from yesterday")))
    }

    @Test
    fun `asks before it calls, joins, shares, follows, blocks or logs out`() {
        listOf("Call", "Video call", "Join", "Share", "Follow", "Block", "Log out").forEach {
            assertEquals("Tap \"$it\" in Example?", confirmation(tap(button(it))).question)
        }
        assertEquals(Way.ASK, confirmation(tap(button("Call Mom"), "Call Mom?")).way)
        assertTrue(tap(UiNode(className = "android.widget.ImageView", viewId = "a:id/voice_call", clickable = true)) is Verdict.Confirm)
        assertTrue(tap(row("Voice call +998 90 123 45 67", "Mobile")) is Verdict.Confirm)
        listOf("Sign out of all accounts", "Join with a code").forEach { assertTrue(it, tap(row(it)) is Verdict.Confirm) }
        val swipe = guard.check(AgentAction.Swipe(SwipeDirection.UP), screen(text("Swipe up from here to start a video call with Mom")), null)
        assertTrue(swipe is Verdict.Confirm)
        // The owner has to hear that it is a video call.
        assertEquals("Video call Mom?", confirmation(tap(button("Video call"), "Video call Mom?")).question)
        assertEquals("Tap \"Video call\" in Example?", confirmation(tap(button("Video call"), "Call Mom?")).question)
    }

    @Test
    fun `the question says why it is asked`() {
        assertEquals("Tap \"Mom, Mobile\" (\"Video call\") in Example?", confirmation(tap(row("Mom", "Mobile", "Video call"))).question)
        assertEquals("Tap \"Mom\" (\"Call\") in Example?", confirmation(tap(row("Mom", "Call"), id = "n2")).question)
        val icon = UiNode(className = "android.widget.ImageView", viewId = "a:id/ic_call")
        val unnamed = UiNode(className = "android.widget.FrameLayout", clickable = true, children = listOf(icon))
        assertEquals("Tap \"ic call\" in Example?", confirmation(tap(unnamed)).question)
    }

    @Test
    fun `hanging up, chats about calling and Uzbek view buttons need no question`() {
        listOf("End call", "Leave call", "Decline call", "Kontaktni ko\u2018rib chiqish").forEach { assertEquals(it, Verdict.Allow, tap(button(it))) }
        listOf("Call me later", "Перезвоню", "Я перезвоню позже").forEach { assertEquals(it, Verdict.Allow, tap(row("Mom", "10:24", it))) }
        assertTrue(tap(button("End call and call Mom")) is Verdict.Confirm)
        assertTrue(tap(button("Decline call and block")) is Verdict.Confirm)
        assertTrue(tap(row("Mom", "10:24", "Missed voice call")) is Verdict.Confirm)
    }

    @Test
    fun `everyday words count on a button, not in a long mail`() {
        assertEquals(Verdict.Allow, tap(button("Anna, lunch tomorrow, please call me when you can and share the address")))
        assertTrue(tap(button("WhatsApp voice call +998 90 123 45 67 Mobile")) is Verdict.Confirm)
        assertTrue(tap(button("Join the public group of all the people who live in this house")) is Verdict.Confirm)
        assertTrue(tap(button("Anna, lunch tomorrow, please delete the old address and send me the new one")) is Verdict.Confirm)
    }

    @Test
    fun `follows the owner's word list`() {
        val custom = guard(SafetyRules(words = listOf("open")))
        assertTrue(custom.check(AgentAction.Tap("n1"), screen(button("Open")), null) is Verdict.Confirm)
        assertEquals(Verdict.Allow, custom.check(AgentAction.Tap("n1"), screen(button("Send")), null))
    }

    @Test
    fun `never types into password fields`() {
        val verdict = guard.check(AgentAction.Type("n1", "hunter2"), screen(field(password = true)), null)
        assertTrue(verdict is Verdict.Refuse)
    }

    @Test
    fun `enter sends a message but only searches in a search field`() {
        fun enter(hint: String?, submit: Boolean = true) =
            guard.check(AgentAction.Type("n1", "hi", submit), screen(field(hint)), null)
        assertTrue(enter("Message") is Verdict.Confirm)
        assertTrue(enter(null) is Verdict.Confirm)
        assertEquals(Verdict.Allow, enter("Search settings"))
        assertEquals(Verdict.Allow, enter("Поиск"))
        assertEquals(Verdict.Allow, enter("Message", submit = false))
    }

    @Test
    fun `sees a search field the way the model does`() {
        fun enter(field: UiNode) = guard.check(AgentAction.Type("n1", "komi", submit = true), screen(field), null)
        fun node(text: String? = null, enter: EnterKey? = null, hint: String? = null, vararg inside: UiNode) =
            UiNode(className = "android.widget.EditText", text = text, hint = hint, editable = true, enter = enter, children = inside.toList())
        // Komi Store draws its hint as a text inside the field.
        assertEquals(Verdict.Allow, enter(node(inside = arrayOf(text("Search repo, description…")))))
        assertEquals(Verdict.Allow, enter(node(enter = EnterKey.SEARCH)))
        assertTrue(enter(node(inside = arrayOf(text("Message")))) is Verdict.Confirm)
        assertTrue(enter(node(hint = "Search or write", enter = EnterKey.SEND)) is Verdict.Confirm)
        // What is already typed says nothing about the field.
        assertTrue(enter(node(text = "I can't find my keys")) is Verdict.Confirm)
        assertTrue(enter(node(text = "hi", inside = arrayOf(text("find me")))) is Verdict.Confirm)
    }

    @Test
    fun `closing or clearing everything needs a yes`() {
        listOf("Close all", "CLEAR ALL", "Закрыть всё", "Очистить все").forEach { assertTrue(it, tap(button(it)) is Verdict.Confirm) }
        assertEquals("Close all apps?", confirmation(tap(button("Close all"), "Close all apps?")).question)
        assertEquals("Tap \"Close all\" in Example?", confirmation(tap(button("Close all"), "Remove Telegram?")).question)
        assertEquals(Verdict.Allow, tap(button("Close")))
    }

    @Test
    fun `a number needs no question unless it could be sent`() {
        fun enter(vararg nodes: UiNode) = guard.check(AgentAction.Type("n1", "20", submit = true), screen(*nodes), null)
        assertEquals(Verdict.Allow, enter(field("Page number"), button("Go")))
        assertEquals(Verdict.Allow, enter(field("Cell B2"), button("Share")))
        assertTrue(enter(field("Phone number"), button("Call")) is Verdict.Confirm)
        assertTrue(enter(field("Meeting ID"), button("Join")) is Verdict.Confirm)
        assertTrue(enter(field("Amount"), button("Pay")) is Verdict.Confirm)
        assertTrue(enter(field("Message")) is Verdict.Confirm)
    }

    @Test
    fun `a swipe is free unless the screen says it pays, sends or deletes`() {
        val up = AgentAction.Swipe(SwipeDirection.UP)
        assertEquals(Verdict.Allow, guard.check(up, screen(button("Clock"), button("Pay")), null))
        assertEquals(Verdict.Allow, guard.check(up, screen(text("Swipe up for more")), null))
        assertEquals("Swipe up in Example?", confirmation(guard.check(up, screen(text("Swipe up to send")), null)).question)
        assertEquals(Way.OWNER, confirmation(guard.check(up, screen(text("Slide to pay")), null)).way)
        val recents = screen(button("Telegram"), button("Send money"))
        assertEquals(Verdict.Allow, guard.check(AgentAction.Swipe(SwipeDirection.UP, "n1"), recents, null))
        assertEquals("Swipe up on \"Send money\" in Example?", confirmation(guard.check(AgentAction.Swipe(SwipeDirection.UP, "n2"), recents, null)).question)
        assertTrue(guard.check(up, guard.visible(screen(button("Clock"), packageName = "dev.rainxchzed.mobiledive")), null) is Verdict.Refuse)
    }

    @Test
    fun `a confirm button on a payment page is the owner's part`() {
        fun way(label: String, vararg around: String) =
            confirmation(tap(row(label), id = "n1").let { guard.check(AgentAction.Tap("n1"), screen(row(label), *around.map(::text).toTypedArray()), "Confirm it?") }).way
        for (around in listOf("Kartadan 25 000 so'mni yechish", "С баланса спишется 300 рублей", "25 000 сумов", "300 р", "25 000 so\u02BCm", "10 евро", "Payment", "Total: $51.25", "Jami 50 000 so'm", "Итого 1 200 ₽", "USD 20", "12\u00A0€", "Order summary", "Перевод")) {
            assertEquals(around, Way.OWNER, way("Confirm", around))
        }
        listOf("Submit", "Подтвердить", "Subscribe", "Tasdiqlash").forEach { assertEquals(it, Way.OWNER, way(it, "$9.99 per month")) }
        for (around in listOf("Confirm your email", "Room 20", "So many people", "Рубашка 5", "5 рубашек", "5 рядов", "Сумма 5", "Euro 2024")) {
            assertEquals(around, Way.ASK, way("Confirm", around))
        }
        for (label in listOf("Оплатить 25 000 сум", "Подтвердить 25 000 сум", "Confirm and pay $25.00", "Оплатить заказ на 25 000 сум")) {
            assertEquals(label, Way.OWNER, way(label))
        }
        for (label in listOf("Place your order now", "Subscribe to Premium for $9.99 per month")) {
            assertEquals(label, Way.OWNER, confirmation(tap(button(label))).way)
            val compose = UiNode(className = "android.view.View", clickable = true, children = listOf(text(label), UiNode(className = "android.widget.Button")))
            assertEquals(label, Way.OWNER, confirmation(tap(compose)).way)
        }
        // A date or a count is not an amount, so these are only rows to open.
        listOf("Заказ от 12 мая", "Buy 2 get 1 free").forEach { assertEquals(it, Verdict.Allow, tap(row(it))) }
        listOf("To'lash", "To\u02BBlash", "To\u2018lash", "Sotib olish", "Buyurtma berish").forEach { assertEquals(it, Way.OWNER, way(it)) }
        assertEquals(Way.ASK, way("Yuborish"))
        listOf("O'chirish", "O\u02BBchirib tashlash", "Olib tashlash").forEach { assertEquals(it, Way.ASK, way(it)) }
        assertEquals(Way.ASK, way("Delete", "Payment"))
        val amount = guard.check(AgentAction.Type("n1", "20", submit = true), screen(field("Amount"), text("Payment"), button("Confirm")), null)
        assertEquals(Way.OWNER, confirmation(amount).way)
        val mail = screen(button("Komi. Please confirm your email address to finish signing up"), text("Your order is on its way, $12"))
        assertEquals(Way.ASK, confirmation(guard.check(AgentAction.Tap("n1"), mail, null)).way)
    }

    @Test
    fun `a scroll is checked like the swipe it can turn into`() {
        fun scroll(direction: ScrollDirection, vararg nodes: UiNode) = guard.check(AgentAction.Scroll("n1", direction), screen(*nodes), null)
        val slide = arrayOf(text("Total"), text("Slide to pay"))
        assertEquals(Way.OWNER, confirmation(scroll(ScrollDirection.DOWN, *slide)).way)
        assertEquals(Way.OWNER, confirmation(scroll(ScrollDirection.UP, *slide)).way)
        assertEquals(Verdict.Allow, scroll(ScrollDirection.DOWN, text("Inbox"), button("Pay")))
        assertEquals(Verdict.Allow, scroll(ScrollDirection.DOWN, text("Inbox"), text("Swipe left to delete")))
        assertEquals(Verdict.Allow, scroll(ScrollDirection.DOWN, text("Mom"), text("Can you send me the slides?")))
        // The phone never moves a finger sideways for these.
        assertEquals(Verdict.Allow, scroll(ScrollDirection.LEFT, text("Inbox"), text("Swipe left to delete")))
    }

    @Test
    fun `only the address of a web page counts as a search`() {
        fun enter(hint: String?, id: String? = null) = guard.check(
            AgentAction.Type("n1", "Main Street 5", submit = true),
            screen(UiNode(className = "android.widget.EditText", hint = hint, viewId = id, editable = true)),
            null,
        )
        for (hint in listOf("Delivery address", "Email address", "Address", "Адрес доставки")) assertTrue(hint, enter(hint) is Verdict.Confirm)
        for (hint in listOf("Search or enter web address", "Search Google or type URL", "Search or enter address", "Введите запрос или адрес")) {
            assertEquals(hint, Verdict.Allow, enter(hint))
        }
        assertEquals(Verdict.Allow, enter(null, "com.android.chrome:id/url_bar"))
        assertEquals(Verdict.Allow, enter(null, "a:id/address_bar"))
    }

    @Test
    fun `hides blocked apps and only lets the agent leave`() {
        val bank = screen(button("Balance 1234"), packageName = "com.example.mybank")
        assertHidden(bank, "1234")
        val hidden = guard.visible(bank)
        assertEquals(Verdict.Allow, guard.check(AgentAction.Press(GlobalKey.HOME), hidden, null))
        assertEquals(Verdict.Allow, guard.check(AgentAction.OpenApp("Clock"), hidden, null))
        assertTrue(guard.check(AgentAction.Press(GlobalKey.BACK), hidden, null) is Verdict.Refuse)
        assertTrue(guard.check(AgentAction.Tap("n1"), hidden, null) is Verdict.Refuse)
    }

    @Test
    fun `hides this app, permission dialogs and Samsung accessibility pages`() {
        listOf("dev.rainxchzed.mobiledive", "com.google.android.permissioncontroller", "com.samsung.accessibility")
            .forEach { assertHidden(screen(button("Allow"), packageName = it), "\"Allow\"") }
    }

    @Test
    fun `keeps the agent out of accessibility and security pages`() {
        val main = settings(text("Settings"), row("Display", "Brightness"), row("Accessibility", "Vision"), row("Security"))
        assertSame(main, guard.visible(main))
        assertEquals(Verdict.Allow, guard.check(AgentAction.Tap("n2"), main, null))
        assertTrue(guard.check(AgentAction.Tap("n5"), main, null) is Verdict.Refuse)
        assertTrue(guard.check(AgentAction.Tap("n8"), main, null) is Verdict.Refuse)
        assertHidden(settings(text("Accessibility"), row("TalkBack")), "TalkBack")
        assertHidden(settings(row("TalkBack"), title = "Accessibility"), "TalkBack")
    }

    @Test
    fun `keeps the agent off the settings pages about this app`() {
        assertHidden(settings(text("App info"), text("Mobiledive"), button("Force stop")), "Force stop")
        val list = settings(text("Apps"), row("Clock"), row("Mobiledive"))
        assertFalse(guard.visible(list).hidden)
        assertTrue(guard.check(AgentAction.Tap("n4"), list, null) is Verdict.Refuse)
    }
}
