package dev.rainxchzed.mobiledev.ui.debug

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.rainxchzed.mobiledev.ui.theme.MobilediveTheme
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
            Text(if (state.serviceConnected) "Service connected" else "Service off")
            Button(onClick = { onAction(DebugAction.OnSnapshotClick) }, enabled = state.countdown == 0) {
                Text(if (state.countdown > 0) "Reading in ${state.countdown}" else "Log snapshot in 4 s")
            }
            Text(
                text = state.output,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

@Preview
@Composable
private fun DebugScreenPreview() {
    MobilediveTheme {
        DebugScreen(state = DebugState(serviceConnected = true, output = "App: Settings"), onAction = {})
    }
}
