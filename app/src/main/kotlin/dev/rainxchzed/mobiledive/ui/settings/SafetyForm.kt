package dev.rainxchzed.mobiledive.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.rainxchzed.mobiledive.R
import dev.rainxchzed.mobiledive.ui.common.Note
import dev.rainxchzed.mobiledive.ui.common.Section

@Composable
fun SafetyForm(words: List<String>, onAction: (SettingsAction) -> Unit, onOpenBlockedApps: () -> Unit) {
    var editing by remember { mutableStateOf(false) }
    Section(stringResource(R.string.safety)) {
        Note(stringResource(R.string.safety_note))
        LinkRow(stringResource(R.string.risky_words), pluralStringResource(R.plurals.risky_words_note, words.size, words.size)) { editing = true }
        Note(stringResource(R.string.risky_words_countdown))
        LinkRow(stringResource(R.string.blocked_apps), stringResource(R.string.blocked_apps_note), onOpenBlockedApps)
    }
    if (editing) {
        WordsDialog(words, onDismiss = { editing = false }) {
            editing = false
            onAction(it)
        }
    }
}

@Composable
private fun LinkRow(title: String, note: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Note(note)
    }
}

@Composable
private fun WordsDialog(words: List<String>, onDismiss: () -> Unit, onAction: (SettingsAction) -> Unit) {
    var text by remember { mutableStateOf(words.joinToString("\n")) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.risky_words)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Note(stringResource(R.string.risky_words_hint))
                OutlinedTextField(text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = { onAction(SettingsAction.OnRiskyWordsSave(text.lines().map(String::trim).filter(String::isNotEmpty).distinct())) }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = { onAction(SettingsAction.OnRiskyWordsReset) }) { Text(stringResource(R.string.risky_words_reset)) }
        },
    )
}
