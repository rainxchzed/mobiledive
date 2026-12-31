package dev.rainxchzed.mobiledive.ui.pill

import android.icu.text.CompactDecimalFormat
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.rainxchzed.mobiledive.R
import dev.rainxchzed.mobiledive.agent.AgentStatus
import dev.rainxchzed.mobiledive.agent.Spent
import dev.rainxchzed.mobiledive.safety.Confirmation
import dev.rainxchzed.mobiledive.safety.Way
import dev.rainxchzed.mobiledive.ui.common.AppIconButton
import dev.rainxchzed.mobiledive.ui.common.Note
import dev.rainxchzed.mobiledive.ui.common.text
import dev.rainxchzed.mobiledive.ui.theme.MobilediveTheme
import dev.rainxchzed.mobiledive.voice.Card
import dev.rainxchzed.mobiledive.voice.Conversation
import dev.rainxchzed.mobiledive.voice.ConversationState
import dev.rainxchzed.mobiledive.voice.MicLook
import java.util.Locale

private const val HOLD_MILLIS = 250L

private class PillActions(
    val onStop: () -> Unit = {},
    val onEnd: () -> Unit = {},
    val onType: () -> Unit = {},
    val onTyping: () -> Unit = {},
    val onAnswer: (String) -> Unit = {},
    val onDecision: (Boolean) -> Unit = {},
)

@Composable
fun Pill(state: ConversationState, conversation: Conversation) {
    val actions = remember(conversation) {
        PillActions(
            onStop = conversation::onStopClick,
            onEnd = conversation::end,
            onType = conversation::onTypeClick,
            onTyping = conversation::onSign,
            onAnswer = conversation::onAnswer,
            onDecision = conversation::onDecision,
        )
    }
    val talk = stringResource(R.string.pill_talk)
    PillContent(
        state,
        actions,
        Modifier
            .holdToTalk(conversation)
            .semantics {
                onClick(talk) {
                    conversation.onTap()
                    true
                }
            },
    )
}

// Sits on the whole pill, so a held finger is never lost when the content under it changes.
private fun Modifier.holdToTalk(conversation: Conversation) = pointerInput(conversation) {
    awaitEachGesture {
        awaitFirstDown()
        try {
            withTimeout(HOLD_MILLIS) { waitForUpOrCancellation() }?.let { conversation.onTap() }
        } catch (_: PointerEventTimeoutCancellationException) {
            conversation.onHold()
            // An injected gesture can cancel a real touch, and what was said until then still counts.
            do {
                val event = awaitPointerEvent()
            } while (event.changes.any { it.pressed })
            conversation.onRelease()
        }
    }
}

@Composable
private fun PillContent(state: ConversationState, actions: PillActions, modifier: Modifier = Modifier) {
    val maxWidth = (LocalConfiguration.current.screenWidthDp - 16).coerceAtMost(420).dp
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(28.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.padding(8.dp).widthIn(max = maxWidth).then(modifier),
    ) {
        val expanded = state.card != null && state.card !is Card.Working
        Column(if (expanded) Modifier.width(maxWidth) else Modifier) {
            PillLine(state, actions, expanded)
            if (expanded) PillBody(state.card, actions)
        }
    }
}

@Composable
private fun PillLine(state: ConversationState, actions: PillActions, expanded: Boolean) {
    Row(
        modifier = Modifier.heightIn(min = 56.dp).padding(start = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MicBadge(state)
        val text = if (expanded) Modifier.weight(1f) else Modifier.weight(1f, fill = false)
        Column(text.widthIn(min = 72.dp).padding(horizontal = 12.dp)) {
            val heard = state.hearing?.takeIf { it.isNotBlank() }
            Text(
                text = heard ?: statusText(state),
                style = MaterialTheme.typography.titleSmall,
                maxLines = if (heard == null) 1 else 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (state.spent.tokens > 0 && state.spent.budget > 0) {
                Text(
                    text = usageText(state),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (state.running) AppIconButton(R.drawable.ic_stop, stringResource(R.string.pill_stop_task), actions.onStop)
        AppIconButton(R.drawable.ic_close, stringResource(R.string.pill_end), actions.onEnd)
    }
}

@Composable
private fun statusText(state: ConversationState): String {
    val card = state.card
    return when {
        state.hearing != null -> stringResource(R.string.pill_hearing)
        state.mic == MicLook.SPEAKING -> stringResource(R.string.pill_speaking)
        card is Card.Working -> card.status.text(LocalResources.current)
        state.mic == MicLook.OFF -> stringResource(R.string.pill_mic_off)
        else -> stringResource(R.string.pill_listening)
    }
}

@Composable
private fun usageText(state: ConversationState): String {
    val format = remember { CompactDecimalFormat.getInstance(Locale.getDefault(), CompactDecimalFormat.CompactStyle.SHORT) }
    val tokens = stringResource(R.string.pill_tokens, format.format(state.spent.tokens), format.format(state.spent.budget))
    return if (state.steps == 0) tokens else pluralStringResource(R.plurals.pill_steps, state.steps, state.steps, tokens)
}

@Composable
private fun MicBadge(state: ConversationState) {
    val colors = MaterialTheme.colorScheme
    val hearing = state.hearing != null
    val fill by animateColorAsState(
        when {
            state.mic == MicLook.OFF -> colors.surfaceVariant
            hearing -> colors.tertiary
            else -> colors.primary
        },
    )
    val onFill = when {
        state.mic == MicLook.OFF -> colors.onSurfaceVariant
        hearing -> colors.onTertiary
        else -> colors.onPrimary
    }
    Box(contentAlignment = Alignment.Center) {
        if (hearing) Pulse()
        Surface(color = fill, contentColor = onFill, shape = CircleShape, modifier = Modifier.size(40.dp)) {
            Box(contentAlignment = Alignment.Center) {
                if (state.mic == MicLook.WORKING) {
                    CircularProgressIndicator(Modifier.fillMaxSize().padding(2.dp), color = onFill, strokeWidth = 2.dp)
                }
                Icon(
                    painter = painterResource(if (state.mic == MicLook.SPEAKING) R.drawable.ic_speaker else R.drawable.ic_mic),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun Pulse() {
    val pulse by rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(900), RepeatMode.Restart))
    val color = MaterialTheme.colorScheme.tertiary
    Box(
        Modifier
            .size(40.dp)
            .graphicsLayer {
                scaleX = 1f + pulse * 0.28f
                scaleY = scaleX
                alpha = 0.45f * (1f - pulse)
            }
            .background(color, CircleShape),
    )
}

@Composable
private fun PillBody(card: Card, actions: PillActions) {
    val resources = LocalResources.current
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (card) {
            is Card.Working -> Unit
            is Card.Asking -> Asking(card, actions)
            is Card.Confirming -> Confirming(card.confirmation, actions)
            is Card.CountingDown -> CountingDown(card, actions)
            is Card.KeepGoing -> {
                BodyText(card.limit.text(resources))
                YesNoButtons(R.string.pill_go_on, R.string.pill_stop_here, actions)
            }
            is Card.Result -> BodyText(card.outcome.text(resources))
            is Card.Problem -> BodyText(card.problem.text())
            Card.NothingHeard -> BodyText(stringResource(R.string.pill_nothing_heard))
        }
    }
}

@Composable
private fun BodyText(text: String) {
    Text(
        text = text,
        modifier = Modifier.heightIn(max = 140.dp).verticalScroll(rememberScrollState()),
        style = MaterialTheme.typography.bodyLarge,
    )
}

@Composable
private fun Asking(card: Card.Asking, actions: PillActions) {
    BodyText(card.question)
    if (card.typing) return AnswerField(actions)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AppIconButton(R.drawable.ic_keyboard, stringResource(R.string.pill_type), actions.onType)
        val done = stringResource(R.string.pill_done_answer)
        if (card.handsOn) FilledTonalButton(onClick = { actions.onAnswer(done) }) { Text(stringResource(R.string.pill_done)) }
        Note(stringResource(if (card.handsOn) R.string.pill_done_hint else R.string.pill_answer_hint))
    }
}

@Composable
private fun Confirming(confirmation: Confirmation, actions: PillActions) {
    BodyText(confirmation.question)
    if (confirmation.question != "${confirmation.fact}?") Note(confirmation.fact)
    YesNoButtons(R.string.pill_allow, R.string.pill_deny, actions)
}

@Composable
private fun YesNoButtons(yes: Int, no: Int, actions: PillActions) {
    FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(onClick = { actions.onDecision(true) }) { Text(stringResource(yes), softWrap = false) }
        FilledTonalButton(onClick = { actions.onDecision(false) }) { Text(stringResource(no), softWrap = false) }
        Note(stringResource(R.string.pill_say_yes_or_no))
    }
}

@Composable
private fun CountingDown(card: Card.CountingDown, actions: PillActions) {
    BodyText(card.confirmation.question)
    Note(card.confirmation.fact)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = { actions.onDecision(false) }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.pill_cancel), softWrap = false)
        }
        Text(
            text = pluralStringResource(R.plurals.pill_seconds_left, card.secondsLeft, card.secondsLeft),
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
private fun AnswerField(actions: PillActions) {
    var answer by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val send = { if (answer.isNotBlank()) actions.onAnswer(answer.trim()) }
    OutlinedTextField(
        value = answer,
        onValueChange = {
            answer = it
            actions.onTyping()
        },
        placeholder = { Text(stringResource(R.string.home_answer_hint)) },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { send() }),
        singleLine = true,
        trailingIcon = { AppIconButton(R.drawable.ic_send, stringResource(R.string.send_answer), send, answer.isNotBlank()) },
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
    )
}

@Preview
@Composable
private fun PillPreview() {
    val spent = Spent(48_000, 500_000)
    MobilediveTheme {
        Column {
            PillContent(ConversationState(open = true), PillActions())
            PillContent(ConversationState(true, MicLook.WORKING, null, Card.Working(AgentStatus.Tapping("Send")), true, 4, spent), PillActions())
            val sending = Confirmation("Sending \"on my way\" to Mom.", "Tap \"Send\" in Messages", Way.COUNTDOWN)
            PillContent(ConversationState(true, card = Card.CountingDown(sending, 4), running = true, steps = 5, spent = spent), PillActions())
        }
    }
}
