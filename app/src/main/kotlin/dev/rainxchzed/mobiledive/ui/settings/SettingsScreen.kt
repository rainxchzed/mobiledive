package dev.rainxchzed.mobiledive.ui.settings

import android.Manifest
import android.icu.text.NumberFormat
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.rainxchzed.mobiledive.BuildConfig
import dev.rainxchzed.mobiledive.R
import dev.rainxchzed.mobiledive.data.AgentSettings
import dev.rainxchzed.mobiledive.ui.common.BackTopBar
import dev.rainxchzed.mobiledive.ui.common.Note
import dev.rainxchzed.mobiledive.ui.common.ObserveAsEvents
import dev.rainxchzed.mobiledive.ui.common.Section
import dev.rainxchzed.mobiledive.ui.theme.MobilediveTheme
import kotlin.math.roundToInt
import org.koin.androidx.compose.koinViewModel

@Composable
fun SettingsRoot(
    onBack: () -> Unit,
    onOpenBlockedApps: () -> Unit,
    onOpenDebug: () -> Unit,
    viewModel: SettingsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    HandleSettingsEvents(viewModel)
    SettingsScreen(state, viewModel::onAction, onBack, onOpenBlockedApps, onOpenDebug)
}

// Android 17 asks before an app may reach servers on the same network.
@Composable
fun HandleSettingsEvents(viewModel: SettingsViewModel) {
    val localNetwork = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.onAction(SettingsAction.OnLocalNetworkAnswer)
    }
    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            SettingsEvent.AskForLocalNetwork ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) {
                    localNetwork.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
                } else {
                    viewModel.onAction(SettingsAction.OnLocalNetworkAnswer)
                }
        }
    }
}

@Composable
fun SettingsScreen(
    state: SettingsState,
    onAction: (SettingsAction) -> Unit,
    onBack: () -> Unit,
    onOpenBlockedApps: () -> Unit,
    onOpenDebug: () -> Unit,
) {
    Scaffold(topBar = { BackTopBar(stringResource(R.string.settings), onBack) }) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            ProviderForm(state, onAction)
            VoiceForm(state, onAction)
            SafetyForm(state.safety.words, onAction, onOpenBlockedApps)
            Limits(state.saved, onAction)
            if (BuildConfig.DEBUG) {
                OutlinedButton(onClick = onOpenDebug) { Text(stringResource(R.string.debug_tools)) }
            }
        }
    }
}

@Composable
private fun Limits(saved: AgentSettings, onAction: (SettingsAction) -> Unit) {
    val steps = remember(saved.maxSteps) { SliderState(saved.maxSteps.toFloat(), 18, 5f..100f) }
    val budget = remember(saved.tokenBudget) { SliderState(saved.tokenBudget / BUDGET_UNIT.toFloat(), 18, 1f..20f) }
    Section(stringResource(R.string.limits)) {
        Note(stringResource(R.string.max_steps_note, steps.value.roundToInt()))
        Slider(
            state = steps,
            onValueChange = { steps.value = it },
            onValueChangeFinished = { onAction(SettingsAction.OnMaxStepsChange(steps.value.roundToInt())) },
        )
        val tokens = budget.value.roundToInt() * BUDGET_UNIT
        Note(stringResource(R.string.token_budget_note, NumberFormat.getIntegerInstance().format(tokens)))
        Slider(
            state = budget,
            onValueChange = { budget.value = it },
            onValueChangeFinished = { onAction(SettingsAction.OnTokenBudgetChange(budget.value.roundToInt() * BUDGET_UNIT)) },
        )
    }
}

private const val BUDGET_UNIT = 100_000

@Preview
@Composable
private fun SettingsScreenPreview() {
    MobilediveTheme { SettingsScreen(SettingsState(), onAction = {}, onBack = {}, onOpenBlockedApps = {}, onOpenDebug = {}) }
}
