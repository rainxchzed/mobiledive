package dev.rainxchzed.mobiledive.ui.home

import android.content.Intent
import android.icu.text.NumberFormat
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.rainxchzed.mobiledive.R
import dev.rainxchzed.mobiledive.agent.AgentOutcome
import dev.rainxchzed.mobiledive.agent.AgentStatus
import dev.rainxchzed.mobiledive.agent.RunState
import dev.rainxchzed.mobiledive.agent.UserPrompt
import dev.rainxchzed.mobiledive.llm.TokenUsage
import dev.rainxchzed.mobiledive.ui.common.AppIconButton
import dev.rainxchzed.mobiledive.ui.common.Note
import dev.rainxchzed.mobiledive.ui.common.NoticeCard
import dev.rainxchzed.mobiledive.ui.common.ObserveAsEvents
import dev.rainxchzed.mobiledive.ui.common.Section
import dev.rainxchzed.mobiledive.ui.common.rememberMicrophone
import dev.rainxchzed.mobiledive.ui.common.text
import dev.rainxchzed.mobiledive.ui.theme.MobilediveTheme
import org.koin.androidx.compose.koinViewModel

@Composable
fun HomeRoot(onOpenSettings: () -> Unit, viewModel: HomeViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = LocalActivity.current
    val microphone = rememberMicrophone()
    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            HomeEvent.LeaveApp -> activity?.moveTaskToBack(true)
        }
    }
    HomeScreen(
        state = state,
        microphoneOn = microphone.allowed,
        onAllowMicrophone = microphone.ask,
        onAction = viewModel::onAction,
        onOpenSettings = onOpenSettings,
        onTurnOnService = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: HomeState,
    microphoneOn: Boolean,
    onAllowMicrophone: () -> Unit,
    onAction: (HomeAction) -> Unit,
    onOpenSettings: () -> Unit,
    onTurnOnService: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = { AppIconButton(R.drawable.ic_settings, stringResource(R.string.settings), onOpenSettings) },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (!state.serviceOn) {
                NoticeCard(stringResource(R.string.home_service_off), stringResource(R.string.home_turn_on), onTurnOnService)
            }
            if (!state.configured) {
                NoticeCard(stringResource(R.string.home_no_provider), stringResource(R.string.home_open_settings), onOpenSettings)
            }
            if (!microphoneOn) {
                NoticeCard(stringResource(R.string.home_microphone_off), stringResource(R.string.home_allow), onAllowMicrophone)
            }
            ConversationButton(state, microphoneOn, onAllowMicrophone, onAction)
            GoalInput(state, onAction)
            RunPanel(state, onAction)
            if (state.run.steps.isNotEmpty()) StepList(state.run.steps)
        }
    }
}

@Composable
private fun ConversationButton(
    state: HomeState,
    microphoneOn: Boolean,
    onAllowMicrophone: () -> Unit,
    onAction: (HomeAction) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(
            onClick = { if (microphoneOn || state.talking) onAction(HomeAction.OnConversationClick) else onAllowMicrophone() },
            enabled = state.canTalk,
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
        ) {
            Icon(painterResource(if (state.talking) R.drawable.ic_close else R.drawable.ic_mic), contentDescription = null)
            Text(
                text = stringResource(if (state.talking) R.string.pill_end else R.string.home_start_conversation),
                modifier = Modifier.padding(start = 12.dp),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        Note(stringResource(R.string.home_conversation_note))
    }
}

@Composable
private fun GoalInput(state: HomeState, onAction: (HomeAction) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.home_goal_label), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = state.goal,
            onValueChange = { onAction(HomeAction.OnGoalChange(it)) },
            placeholder = { Text(stringResource(R.string.home_goal_hint)) },
            textStyle = MaterialTheme.typography.bodyLarge,
            shape = MaterialTheme.shapes.large,
            minLines = 2,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )
        if (state.run.running) {
            FilledTonalButton(
                onClick = { onAction(HomeAction.OnStopClick) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) {
                Icon(painterResource(R.drawable.ic_stop), contentDescription = null, modifier = Modifier.size(20.dp))
                Text(stringResource(R.string.stop), Modifier.padding(start = 8.dp))
            }
        } else {
            FilledTonalButton(
                onClick = { onAction(HomeAction.OnRunClick) },
                enabled = state.canRun,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text(stringResource(R.string.run)) }
        }
    }
}

@Composable
private fun RunPanel(state: HomeState, onAction: (HomeAction) -> Unit) {
    val run = state.run
    if (!run.running && run.outcome == null) return
    val resources = LocalResources.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().animateContentSize(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (run.running) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.5.dp)
                    Text(run.status.text(resources), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleMedium)
                }
            }
            (run.prompt as? UserPrompt.Question)?.let { QuestionBox(it.text, state.answer, onAction) }
            run.outcome?.let { Text(it.text(resources), style = MaterialTheme.typography.titleMedium) }
            if (run.usage.total > 0) Note(run.usage.text())
        }
    }
}

@Composable
private fun QuestionBox(question: String, answer: String, onAction: (HomeAction) -> Unit) {
    Text(question, style = MaterialTheme.typography.bodyLarge)
    OutlinedTextField(
        value = answer,
        onValueChange = { onAction(HomeAction.OnAnswerChange(it)) },
        placeholder = { Text(stringResource(R.string.home_answer_hint)) },
        trailingIcon = {
            AppIconButton(
                icon = R.drawable.ic_send,
                description = stringResource(R.string.send_answer),
                onClick = { onAction(HomeAction.OnSendAnswerClick) },
                enabled = answer.isNotBlank(),
            )
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun TokenUsage.text(): String {
    val format = NumberFormat.getIntegerInstance()
    return stringResource(R.string.home_tokens, format.format(total), format.format(input), format.format(output))
}

@Composable
private fun StepList(steps: List<String>) {
    Section(stringResource(R.string.home_steps)) {
        steps.forEachIndexed { index, step ->
            Row {
                Text(
                    text = "${index + 1}",
                    modifier = Modifier.width(32.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(step, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Preview
@Composable
private fun HomeScreenPreview() {
    MobilediveTheme {
        HomeScreen(
            state = HomeState(
                goal = "Set a 5 minute timer",
                run = RunState(
                    status = AgentStatus.Tapping("Start"),
                    steps = listOf("open app \"Clock\": Opened Clock", "tap \"Timer\": done"),
                    usage = TokenUsage(4_812, 210),
                    outcome = AgentOutcome.Finished("I set a 5 minute timer and started it."),
                ),
            ),
            microphoneOn = true,
            onAllowMicrophone = {},
            onAction = {},
            onOpenSettings = {},
            onTurnOnService = {},
        )
    }
}
