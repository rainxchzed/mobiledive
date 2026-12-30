package dev.rainxchzed.mobiledive.ui.debug

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.rainxchzed.mobiledive.agent.GlobalKey
import dev.rainxchzed.mobiledive.agent.ScrollDirection
import dev.rainxchzed.mobiledive.ui.theme.MobilediveTheme
import org.koin.androidx.compose.koinViewModel

@Composable
fun DebugRoot(viewModel: DebugViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    DebugScreen(state = state, onAction = viewModel::onAction)
}

@Composable
fun DebugScreen(state: DebugState, onAction: (DebugAction) -> Unit) {
    Scaffold { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Debug", style = MaterialTheme.typography.headlineMedium)
            Text(
                when {
                    state.countdown > 0 -> "Running in ${state.countdown}, switch to the app to test"
                    state.serviceConnected -> "Service connected"
                    else -> "Service off"
                },
            )
            OutlinedTextField(
                value = state.target,
                onValueChange = { onAction(DebugAction.OnTargetChange(it)) },
                label = { Text("Node id, label or app name") },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.text,
                onValueChange = { onAction(DebugAction.OnTextChange(it)) },
                label = { Text("Text to type") },
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("Log snapshot", state) { onAction(DebugAction.OnSnapshotClick) }
                ActionButton("Tap", state) { onAction(DebugAction.OnTapClick) }
                ActionButton("Long press", state) { onAction(DebugAction.OnLongPressClick) }
                ActionButton("Type", state) { onAction(DebugAction.OnTypeClick) }
                ActionButton("Open app", state) { onAction(DebugAction.OnOpenAppClick) }
                ScrollDirection.entries.forEach { direction ->
                    ActionButton("Scroll ${direction.name.lowercase()}", state) {
                        onAction(DebugAction.OnScrollClick(direction))
                    }
                }
                GlobalKey.entries.forEach { key ->
                    ActionButton(key.name.lowercase().replaceFirstChar(Char::uppercase), state) {
                        onAction(DebugAction.OnKeyClick(key))
                    }
                }
            }
            Text(
                text = state.output,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

@Composable
private fun ActionButton(label: String, state: DebugState, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, enabled = state.countdown == 0) { Text(label) }
}

@Preview
@Composable
private fun DebugScreenPreview() {
    MobilediveTheme {
        DebugScreen(state = DebugState(serviceConnected = true, output = "App: Settings"), onAction = {})
    }
}
