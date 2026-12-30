package dev.rainxchzed.mobiledive.ui.bubble

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.rainxchzed.mobiledive.R
import dev.rainxchzed.mobiledive.agent.AgentStatus
import dev.rainxchzed.mobiledive.ui.common.AppIconButton
import dev.rainxchzed.mobiledive.ui.common.Note
import dev.rainxchzed.mobiledive.ui.common.text
import dev.rainxchzed.mobiledive.ui.theme.MobilediveTheme

const val MIC_WINDOW_DP = 72
private val cardShape = RoundedCornerShape(24.dp)

@Composable
fun BubbleMic(state: BubbleState) {
    val colors = MaterialTheme.colorScheme
    val look = state.mic
    val listening = look == MicLook.LISTENING
    val fill by animateColorAsState(if (listening) colors.tertiary else colors.primary)
    val onFill = if (listening) colors.onTertiary else colors.onPrimary
    Box(Modifier.size(MIC_WINDOW_DP.dp), contentAlignment = Alignment.Center) {
        if (listening) Pulse()
        Surface(color = fill, contentColor = onFill, shape = CircleShape, shadowElevation = 4.dp, modifier = Modifier.size(56.dp)) {
            Box(contentAlignment = Alignment.Center) {
                if (look == MicLook.WORKING) {
                    CircularProgressIndicator(Modifier.fillMaxSize().padding(3.dp), color = onFill, strokeWidth = 2.5.dp)
                }
                Icon(
                    painter = painterResource(if (look == MicLook.SPEAKING) R.drawable.ic_speaker else R.drawable.ic_mic),
                    contentDescription = stringResource(if (look == MicLook.SPEAKING) R.string.bubble_silence else R.string.bubble_talk),
                    modifier = Modifier.size(26.dp),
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
            .size(56.dp)
            .graphicsLayer {
                scaleX = 1f + pulse * 0.28f
                scaleY = scaleX
                alpha = 0.45f * (1f - pulse)
            }
            .background(color, CircleShape),
    )
}

@Composable
fun BubbleCardView(state: BubbleState, controller: BubbleController) {
    val card = state.card ?: return
    BubbleCardContent(
        card = card,
        running = state.running,
        onStop = controller::onStopClick,
        onClose = controller::onCloseClick,
        onType = controller::onTypeClick,
        onAnswer = controller::onAnswer,
        onDecision = controller::onDecision,
    )
}

@Composable
private fun BubbleCardContent(
    card: BubbleCard,
    running: Boolean,
    onStop: () -> Unit,
    onClose: () -> Unit,
    onType: () -> Unit,
    onAnswer: (String) -> Unit,
    onDecision: (Boolean) -> Unit,
) {
    val maxWidth = (LocalConfiguration.current.screenWidthDp - MIC_WINDOW_DP - 12).coerceAtMost(340).dp
    Box(Modifier.padding(vertical = 8.dp, horizontal = 2.dp)) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = cardShape,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.widthIn(max = maxWidth).heightIn(min = 56.dp),
        ) {
            val resources = LocalResources.current
            when (card) {
                is BubbleCard.Listening -> CardColumn {
                    card.question?.let { Note(it) }
                    CardLine(running, onStop) {
                        if (card.text.isEmpty()) {
                            Note(stringResource(if (card.released) R.string.bubble_got_it else R.string.bubble_listening))
                        } else {
                            Text(card.text, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                is BubbleCard.Working -> CardColumn {
                    CardLine(running, onStop) {
                        Text(card.status.text(resources), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                is BubbleCard.Asking -> AskingCard(card, onStop, onType, onAnswer)
                is BubbleCard.Confirming -> ConfirmingCard(card, onStop, onDecision)
                is BubbleCard.Result -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = card.outcome.text(resources),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(start = 18.dp, top = 14.dp, bottom = 14.dp),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    AppIconButton(R.drawable.ic_close, stringResource(R.string.close), onClose)
                }
                is BubbleCard.Notice -> CardColumn {
                    CardLine(running, onStop) { Text(card.notice.text(), style = MaterialTheme.typography.bodyLarge) }
                }
            }
        }
    }
}

@Composable
private fun CardColumn(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.padding(start = 18.dp, end = 8.dp, top = 6.dp, bottom = 6.dp).heightIn(min = 44.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) { content() }
}

@Composable
private fun CardLine(running: Boolean, onStop: () -> Unit, content: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1f, fill = false).padding(end = if (running) 0.dp else 10.dp)) { content() }
        if (running) StopButton(onStop)
    }
}

@Composable
private fun StopButton(onStop: () -> Unit) {
    Button(
        onClick = onStop,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
        contentPadding = ButtonDefaults.TextButtonContentPadding,
    ) {
        Icon(painterResource(R.drawable.ic_stop), contentDescription = null, modifier = Modifier.size(18.dp))
        Text(stringResource(R.string.stop), Modifier.padding(start = 6.dp, end = 4.dp), softWrap = false)
    }
}

@Composable
private fun AskingCard(card: BubbleCard.Asking, onStop: () -> Unit, onType: () -> Unit, onAnswer: (String) -> Unit) {
    Column(Modifier.padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 8.dp), Arrangement.spacedBy(8.dp)) {
        Text(card.question, style = MaterialTheme.typography.titleMedium)
        if (card.typing) {
            AnswerField(onAnswer)
        } else {
            Note(stringResource(R.string.bubble_answer_hint))
        }
        FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!card.typing) {
                AppIconButton(R.drawable.ic_keyboard, stringResource(R.string.bubble_type), onType)
                val goOn = stringResource(R.string.bubble_continue_answer)
                FilledTonalButton(onClick = { onAnswer(goOn) }) { Text(stringResource(R.string.bubble_continue), softWrap = false) }
            }
            StopButton(onStop)
        }
    }
}

@Composable
private fun ConfirmingCard(card: BubbleCard.Confirming, onStop: () -> Unit, onDecision: (Boolean) -> Unit) {
    val (question, fact) = card.confirmation
    Column(Modifier.padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 8.dp), Arrangement.spacedBy(8.dp)) {
        Text(question, style = MaterialTheme.typography.titleMedium)
        if (question != "$fact?") Text(fact, style = MaterialTheme.typography.bodyMedium)
        Note(stringResource(if (card.listening) R.string.bubble_say_yes_or_no else R.string.bubble_tap_to_decide))
        FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { onDecision(true) }) { Text(stringResource(R.string.bubble_allow), softWrap = false) }
            FilledTonalButton(onClick = { onDecision(false) }) { Text(stringResource(R.string.bubble_deny), softWrap = false) }
            StopButton(onStop)
        }
    }
}

@Composable
private fun AnswerField(onAnswer: (String) -> Unit) {
    var answer by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val send = { if (answer.isNotBlank()) onAnswer(answer.trim()) }
    OutlinedTextField(
        value = answer,
        onValueChange = { answer = it },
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
private fun BubblePreview() {
    MobilediveTheme {
        Row {
            BubbleCardContent(BubbleCard.Working(AgentStatus.Tapping("Send")), true, {}, {}, {}, {}, {})
            BubbleMic(BubbleState(MicLook.WORKING))
        }
    }
}
