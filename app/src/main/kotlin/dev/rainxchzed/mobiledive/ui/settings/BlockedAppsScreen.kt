package dev.rainxchzed.mobiledive.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.rainxchzed.mobiledive.R
import dev.rainxchzed.mobiledive.ui.common.BackTopBar
import dev.rainxchzed.mobiledive.ui.common.Note
import org.koin.androidx.compose.koinViewModel

@Composable
fun BlockedAppsRoot(onBack: () -> Unit, viewModel: BlockedAppsViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    BlockedAppsScreen(state, viewModel::onAction, onBack)
}

@Composable
fun BlockedAppsScreen(state: BlockedAppsState, onAction: (BlockedAppsAction) -> Unit, onBack: () -> Unit) {
    Scaffold(topBar = { BackTopBar(stringResource(R.string.blocked_apps), onBack) }) { padding ->
        if (state.loading) {
            Box(Modifier.padding(padding).fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        ) {
            item {
                Column(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(16.dp)) {
                    Note(stringResource(R.string.blocked_apps_explain))
                    OutlinedTextField(
                        value = state.query,
                        onValueChange = { onAction(BlockedAppsAction.OnQueryChange(it)) },
                        placeholder = { Text(stringResource(R.string.blocked_apps_search)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            items(state.rows, key = { it.app.packageName }) { row ->
                AppRowView(row) { onAction(BlockedAppsAction.OnToggle(row.app.packageName, it)) }
            }
        }
    }
}

@Composable
private fun AppRowView(row: AppRow, onToggle: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(row.blocked, enabled = !row.locked, role = Role.Switch, onValueChange = onToggle)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(row.app.label, style = MaterialTheme.typography.bodyLarge)
            if (row.locked) Note(stringResource(R.string.blocked_apps_always))
        }
        Switch(checked = row.blocked, onCheckedChange = null, enabled = !row.locked)
    }
}
