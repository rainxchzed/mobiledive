package dev.rainxchzed.mobiledive.ui.setup

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.rainxchzed.mobiledive.R
import dev.rainxchzed.mobiledive.llm.ConnectionResult
import dev.rainxchzed.mobiledive.ui.common.Note
import dev.rainxchzed.mobiledive.ui.common.ObserveAsEvents
import dev.rainxchzed.mobiledive.ui.common.openAppSettings
import dev.rainxchzed.mobiledive.ui.common.rememberMicrophone
import dev.rainxchzed.mobiledive.ui.settings.HandleSettingsEvents
import dev.rainxchzed.mobiledive.ui.settings.ProviderForm
import dev.rainxchzed.mobiledive.ui.settings.SettingsViewModel
import dev.rainxchzed.mobiledive.ui.theme.MobilediveTheme
import org.koin.androidx.compose.koinViewModel

private const val STEPS = 3

@Composable
fun SetupRoot(
    onDone: () -> Unit,
    viewModel: SetupViewModel = koinViewModel(),
    provider: SettingsViewModel = koinViewModel(),
) {
    val context = LocalContext.current
    val microphone = rememberMicrophone()
    val serviceOn by viewModel.serviceOn.collectAsStateWithLifecycle()
    val providerState by provider.state.collectAsStateWithLifecycle()
    var step by rememberSaveable { mutableIntStateOf(0) }
    val next: () -> Unit = { if (step == STEPS - 1) viewModel.onFinish() else step++ }

    HandleSettingsEvents(provider)
    ObserveAsEvents(viewModel.finished) { onDone() }
    BackHandler(enabled = step > 0) { step-- }

    when (step) {
        0 -> SetupStep(
            step = step,
            title = R.string.setup_provider_title,
            text = R.string.setup_provider_text,
            done = providerState.testResult is ConnectionResult.Works,
            onNext = next,
        ) {
            ProviderForm(providerState, provider::onAction, showDataNote = false)
            Note(stringResource(R.string.setup_provider_test))
        }
        1 -> SetupStep(step, R.string.setup_service_title, R.string.setup_service_text, serviceOn, next) {
            ServiceStep(
                serviceOn = serviceOn,
                onOpenAccessibility = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                onOpenAppInfo = context::openAppSettings,
            )
        }
        else -> SetupStep(step, R.string.setup_microphone_title, R.string.setup_microphone_text, microphone.allowed, next) {
            if (microphone.allowed) {
                DoneMark()
            } else {
                FilledTonalButton(onClick = microphone.ask) { Text(stringResource(R.string.setup_microphone_allow)) }
            }
        }
    }
}

@Composable
private fun SetupStep(
    step: Int,
    title: Int,
    text: Int,
    done: Boolean,
    onNext: () -> Unit,
    content: @Composable () -> Unit,
) {
    Scaffold(bottomBar = { SetupButtons(last = step == STEPS - 1, done, onNext) }) { padding ->
        key(step) {
            Column(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LinearProgressIndicator(progress = { (step + 1f) / STEPS }, modifier = Modifier.fillMaxWidth())
                    Note(stringResource(R.string.setup_step, step + 1, STEPS))
                    Text(stringResource(title), style = MaterialTheme.typography.headlineMedium)
                    Text(stringResource(text), style = MaterialTheme.typography.bodyLarge)
                }
                content()
            }
        }
    }
}

@Composable
private fun SetupButtons(last: Boolean, done: Boolean, onNext: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!done) TextButton(onClick = onNext) { Text(stringResource(R.string.setup_skip)) }
        Button(onClick = onNext, enabled = done, modifier = Modifier.padding(start = 8.dp).heightIn(min = 48.dp)) {
            Text(stringResource(if (last) R.string.setup_finish else R.string.setup_next))
        }
    }
}

@Composable
private fun ServiceStep(serviceOn: Boolean, onOpenAccessibility: () -> Unit, onOpenAppInfo: () -> Unit) {
    if (serviceOn) return DoneMark()
    Text(stringResource(R.string.setup_service_steps), style = MaterialTheme.typography.bodyLarge)
    FilledTonalButton(onClick = onOpenAccessibility) { Text(stringResource(R.string.setup_service_open)) }
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.large,
    ) {
        Column(Modifier.fillMaxWidth().padding(20.dp), Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.setup_restricted_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.setup_restricted_text), style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = onOpenAppInfo) { Text(stringResource(R.string.setup_restricted_open)) }
        }
    }
}

@Composable
private fun DoneMark() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(
            painter = painterResource(R.drawable.ic_check),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(28.dp),
        )
        Text(stringResource(R.string.setup_done_mark), style = MaterialTheme.typography.titleMedium)
    }
}

@Preview
@Composable
private fun SetupStepPreview() {
    MobilediveTheme {
        SetupStep(1, R.string.setup_service_title, R.string.setup_service_text, done = false, onNext = {}) {
            ServiceStep(serviceOn = false, onOpenAccessibility = {}, onOpenAppInfo = {})
        }
    }
}
