package dev.rainxchzed.mobiledive.safety

import dev.rainxchzed.mobiledive.accessibility.EnterKey
import dev.rainxchzed.mobiledive.accessibility.ScreenSerializer
import dev.rainxchzed.mobiledive.accessibility.ScreenSnapshot
import dev.rainxchzed.mobiledive.accessibility.UiNode
import dev.rainxchzed.mobiledive.agent.AgentAction
import dev.rainxchzed.mobiledive.agent.GlobalKey
import dev.rainxchzed.mobiledive.agent.ScrollDirection
import dev.rainxchzed.mobiledive.agent.SwipeDirection
import dev.rainxchzed.mobiledive.agent.targetId

data class SafetyRules(
    val words: List<String> = RiskyWords.defaults,
    val blocked: Set<String> = emptySet(),
    val unblocked: Set<String> = emptySet(),
) {
    fun blocks(packageName: String, label: String): Boolean = when (packageName) {
        in blocked -> true
        in unblocked -> false
        else -> BlockedApps.isBlockedByDefault(packageName, label)
    }
}

// What the guard needs to know about this phone.
data class PhoneFacts(
    val ownPackage: String,
    val ownLabel: String,
    val settingsPackages: Set<String>,
    val protectedPages: Set<String>,
)

// Ask waits for a yes, a countdown goes ahead unless the owner objects, and some things only the owner may do.
enum class Way { ASK, COUNTDOWN, OWNER }

// The fact is written by the app and always shown, because the model wrote the question.
data class Confirmation(val question: String, val fact: String, val way: Way = Way.ASK)

sealed interface Verdict {
    data object Allow : Verdict
    data class Confirm(val confirmation: Confirmation) : Verdict
    data class Refuse(val reason: String) : Verdict
}

class SafetyGuard(
    private val rules: SafetyRules,
    private val phone: PhoneFacts,
    ownerWords: () -> OwnerWords = { OwnerWords(emptyList()) },
) {
    private val risky = RiskyWords(rules.words)
    private val saidBack = SaidBack(ownerWords)

    // What the owner already had a countdown for. Doing it again needs a yes.
    private val countedDown = mutableSetOf<String>()

    fun onCountedDown(confirmation: Confirmation) {
        countedDown += confirmation.question
    }

    // Blocked screens never reach the provider: the text is replaced and there is nothing left to tap.
    fun visible(screen: ScreenSnapshot): ScreenSnapshot {
        val reason = when {
            blocksApp(screen.packageName, screen.appLabel) -> "This app is blocked for you."
            isProtectedPage(screen) -> "Only the owner may use this page."
            else -> return screen
        }
        return ScreenSnapshot(
            packageName = screen.packageName,
            appLabel = screen.appLabel,
            windowId = screen.windowId,
            windowTitle = null,
            root = null,
            text = "${ScreenSerializer.header(screen.packageName, screen.appLabel)}\n($reason Its text is hidden and you can't act " +
                "here. You can go home, open another app, ask the owner to do this part, or finish.)",
            nodes = emptyMap(),
            hidden = true,
        )
    }

    fun blocksApp(packageName: String, label: String): Boolean =
        BlockedApps.isAlwaysBlocked(packageName, phone.ownPackage) || rules.blocks(packageName, label)

    fun check(action: AgentAction, screen: ScreenSnapshot, question: String?): Verdict {
        if (screen.hidden) return if (leaves(action)) Verdict.Allow else Verdict.Refuse("You can't act on this screen")
        if (action is AgentAction.Swipe) return checkSwipe(action, screen, question)
        // Up and down can end in a real swipe when the list has no scroll action.
        if (action is AgentAction.Scroll && action.id in screen.nodes) {
            val finger = when (action.direction) {
                ScrollDirection.DOWN -> SwipeDirection.UP
                ScrollDirection.UP -> SwipeDirection.DOWN
                ScrollDirection.LEFT, ScrollDirection.RIGHT -> return Verdict.Allow
            }
            return checkSwipe(AgentAction.Swipe(finger), screen, question)
        }
        val node = action.targetId?.let(screen.nodes::get) ?: return Verdict.Allow
        return when (action) {
            is AgentAction.Tap, is AgentAction.LongPress -> checkTap(action, node, screen, question)
            is AgentAction.Type -> checkTyping(action, node.field(), screen, question)
            else -> Verdict.Allow
        }
    }

    private fun leaves(action: AgentAction): Boolean = when (action) {
        is AgentAction.Press -> action.key != GlobalKey.BACK
        is AgentAction.OpenApp, is AgentAction.Wait, is AgentAction.AskUser, is AgentAction.Done -> true
        else -> false
    }

    private fun checkTap(action: AgentAction, node: UiNode, screen: ScreenSnapshot, question: String?): Verdict {
        val target = node.clickTarget() ?: node
        if (isSettings(screen) && leadsToProtectedPage(target)) {
            return Verdict.Refuse("Only the owner may change accessibility, security and ${phone.ownLabel} settings")
        }
        val labels = actionLabels(node, target)
        val matches = labels.flatMap(::riskyIn).distinct()
        if (matches.isEmpty()) return Verdict.Allow
        // A mail that only mentions "confirm" is not a button that pays.
        val onButton = labels.filter { wordCount(it) <= MAX_BUTTON_WORDS }.flatMap(risky::find)
        val pays = matches.any(RiskyWords::isPaying) || onButton.any { pays(it, screen) }
        val name = node.readableName() ?: target.readableName().orEmpty()
        // "Mom, Mobile" doesn't tell the owner that the button calls.
        val why = if (riskyIn(name).isEmpty()) labels.firstOrNull { riskyIn(it).isNotEmpty() } else null
        val button = when {
            why == null -> quoted(name)
            name.isBlank() -> quoted(why)
            else -> "${quoted(name)} (${quoted(why)})"
        }
        val told = if (action is AgentAction.Tap) asTold(matches, screen, labels) { saidBack.typedMessage(screen, ::isSearch) } else null
        return confirm("Tap $button in ${screen.appLabel}", matches, pays, question, told)
    }

    // "Swipe up to pay" has no button to check, so the text on the screen has to say it.
    private fun checkSwipe(action: AgentAction.Swipe, screen: ScreenSnapshot, question: String?): Verdict {
        val told = screen.nodes.values.mapNotNull { it.label }.filter { swipeWords.find(it).isNotEmpty() && sideways.find(it).isEmpty() }
        val node = action.id?.let(screen.nodes::get)
        val matches = (told.flatMap(risky::find) + node?.let { actionLabels(it, it) }.orEmpty().flatMap(::riskyIn)).distinct()
        if (matches.isEmpty()) return Verdict.Allow
        val on = node?.readableName()?.let { " on \"${ScreenSerializer.clean(it)}\"" }.orEmpty()
        val pays = matches.any { pays(it, screen) }
        return confirm("Swipe ${action.direction.name.lowercase()}$on in ${screen.appLabel}", matches, pays, question, told = null)
    }

    private fun checkTyping(action: AgentAction.Type, field: UiNode, screen: ScreenSnapshot, question: String?): Verdict {
        if (field.password) return Verdict.Refuse("This is a password field. Ask the owner to type it themselves")
        if (!action.submit || !mayEnterSend(action.text, field, screen)) return Verdict.Allow
        val fact = "Type \"${ScreenSerializer.clean(action.text)}\" and press Enter in ${screen.appLabel}"
        // An amount next to a pay button is a payment.
        val pays = action.text.none(Char::isLetter) && riskyButtons(screen).any { pays(it, screen) }
        val told = if (pays) null else asTold(listOf("send"), screen, emptyList()) { action.text }
        return confirm(fact, listOf("send"), pays, question, told)
    }

    // The model's own words are used only when they say what the label says.
    private fun confirm(fact: String, matches: List<String>, pays: Boolean, question: String?, told: String?): Verdict {
        if (pays) {
            return Verdict.Confirm(Confirmation("Payments are your part. $fact yourself if you want to, then say done.", fact, Way.OWNER))
        }
        if (told != null && told !in countedDown) return Verdict.Confirm(Confirmation(told, fact, Way.COUNTDOWN))
        val honest = question?.takeIf { it.length <= MAX_QUESTION && RiskyWords.explains(risky.find(it), matches) }
        return Verdict.Confirm(Confirmation(honest ?: "$fact?", fact))
    }

    // "Confirm" pays when the page around it is about money.
    private fun pays(word: String, screen: ScreenSnapshot): Boolean =
        RiskyWords.isPaying(word) || RiskyWords.mayPay(word) && labels(screen).any(RiskyWords::speaksOfMoney)

    private fun labels(screen: ScreenSnapshot): Sequence<String> =
        screen.root?.descendants().orEmpty().filter { it.visible }.mapNotNull { it.label }

    // A yes was given for the chat, the page and the text that were there when the owner was asked.
    fun isStillThere(asked: ScreenSnapshot, now: ScreenSnapshot, question: String): Boolean =
        !now.hidden && now.packageName == asked.packageName && now.windowId == asked.windowId && saidBack.isSamePlace(asked, now, question)

    // Says back what will happen when the owner asked for exactly this, and is null when they didn't.
    private fun asTold(matches: List<String>, screen: ScreenSnapshot, labels: List<String>, message: () -> String?): String? = when {
        matches.all(RiskyWords::isSending) && labels.flatMap(::words).all { it in plainSend } -> saidBack.send(screen, message())
        matches.all(RiskyWords::isDeleting) -> saidBack.delete(screen)
        else -> null
    }

    private fun actionLabels(node: UiNode, target: UiNode): List<String> {
        val inside = target.descendants().filter { it.visible }.toList()
        val labels = inside.mapNotNull { it.label }
        // Compose builds a button as a box without a name, around the text and an empty button.
        val isButton = target.children.any { it.className == "android.widget.Button" && it.label == null }
        val longest = if (isButton) MAX_BUTTON_WORDS else MAX_WORDS
        val short = if (labels.size <= MAX_LABELS) labels.filter { wordCount(it) <= longest } else emptyList()
        // "Sign out of all accounts" is a whole row in the settings of many apps.
        val only = labels.singleOrNull()?.takeIf { atStart(it).any(RiskyWords::isEveryday) }
        val own = listOfNotNull(node.label, target.label)
        // An icon button without a description often still says what it does in its id.
        val ids = if (own.isEmpty() && labels.isEmpty()) (inside + target).mapNotNull { it.idWords?.replace(camelCase, " ") } else emptyList()
        return (own + short + listOfNotNull(only) + ids).distinct()
    }

    // "Call Mom" is a button, and a long mail with "call" somewhere in it is not.
    private fun riskyIn(label: String): List<String> {
        val everyday = if (spelled(label).size <= MAX_BUTTON_WORDS) risky.find(RiskyWords.withoutHarmless(label)) else atStart(label)
        return risky.find(label).filter { !RiskyWords.isEveryday(it) || it in everyday }
    }

    private fun atStart(label: String) = risky.find(spelled(RiskyWords.withoutHarmless(label)).take(2).joinToString(" "))

    private fun spelled(label: String) = label.split(' ').filter { it.any(Char::isLetter) }

    private fun quoted(label: String) = "\"${ScreenSerializer.clean(label)}\""

    // An amount such as 25 000 or a phone number doesn't make a label long.
    private fun wordCount(label: String) = RiskyWords.withoutAmounts(label).replace(phoneNumber, "").split(' ').count { it.any(Char::isLetterOrDigit) }

    // Enter usually sends text that has words in it. A bare number, such as a page to jump to, needs a sign of sending.
    private fun mayEnterSend(text: String, field: UiNode, screen: ScreenSnapshot): Boolean {
        if (isSearch(field)) return false
        val forMessages = field.enter == EnterKey.SEND || (namesOf(field) + listOfNotNull(field.text)).any { messageWords.find(it).isNotEmpty() }
        return forMessages || text.any(Char::isLetter) || riskyButtons(screen).isNotEmpty()
    }

    private fun isSearch(field: UiNode) = when (field.enter) {
        EnterKey.SEARCH -> true
        EnterKey.SEND -> false
        else -> namesOf(field).any { searchWords.find(it).isNotEmpty() }
    }

    fun isSettings(screen: ScreenSnapshot) = screen.packageName in phone.settingsPackages

    // The same names the model sees. The text in the field doesn't count, because a message can have "find" in it.
    private fun namesOf(field: UiNode) = listOfNotNull(field.hint, field.idWords, field.description) + field.placeholders()

    private fun riskyButtons(screen: ScreenSnapshot): List<String> = screen.nodes.values
        .flatMap { node -> node.clickTarget()?.let { actionLabels(node, it) }.orEmpty() }
        .flatMap(::riskyIn)
        .filterNot(RiskyWords::isBesideTyping)

    private fun isProtectedPage(screen: ScreenSnapshot): Boolean {
        if (!isSettings(screen)) return false
        val headings = screen.root?.let { root -> (sequenceOf(root) + root.descendants()).filter(::isHeading).mapNotNull { it.label } }.orEmpty()
        return (headings + listOfNotNull(screen.windowTitle)).any(::isProtected)
    }

    // Text outside any row or field. In a row it is only a link to the page.
    private fun isHeading(node: UiNode) = node.visible && !node.editable && node.clickTarget() == null

    private fun leadsToProtectedPage(target: UiNode): Boolean =
        (sequenceOf(target) + target.descendants()).mapNotNull { it.label }.any(::isProtected)

    private fun isProtected(label: String): Boolean =
        phone.protectedPages.any { it.equals(label.trim(), ignoreCase = true) } || label.contains(phone.ownLabel, ignoreCase = true)

    private companion object {
        const val MAX_LABELS = 4
        const val MAX_WORDS = 3
        const val MAX_BUTTON_WORDS = 7
        const val MAX_QUESTION = 140
        val plainSend = setOf("send", "message", "sms", "mms", "text", "now", "btn", "button", "icon", "image", "view", "chat")
        val phoneNumber = Regex("""\+?\d[\d\s\u00A0()-]{5,}\d""")
        val camelCase = Regex("""(?<=\p{Ll})(?=\p{Lu})""")
        val messageWords = RiskyWords(listOf("message*", "chat*", "comment*", "reply", "сообщени*", "коммент*", "ответ*"))
        val swipeWords = RiskyWords(listOf("swipe*", "slide", "проведи*", "смахни*", "сдвин*"))
        val sideways = RiskyWords(listOf("left", "right", "влево", "вправо"))
        // Only the address of a web page. An email or a delivery address is part of a form, and Enter can send it.
        val searchWords = RiskyWords(
            listOf(
                "search*", "find", "url*", "address bar", "web address", "site address", "website address", "omnibox", "location bar",
                "поиск*", "искать", "найти", "адресная строка", "адрес сайта", "запрос или адрес",
            ),
        )
    }
}
