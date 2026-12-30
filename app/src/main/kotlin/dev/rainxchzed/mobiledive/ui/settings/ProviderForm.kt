package dev.rainxchzed.mobiledive.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.rainxchzed.mobiledive.R
import dev.rainxchzed.mobiledive.data.Provider
import dev.rainxchzed.mobiledive.llm.AnthropicClient
import dev.rainxchzed.mobiledive.llm.ConnectionResult
import dev.rainxchzed.mobiledive.llm.OpenAiCompatibleClient
import dev.rainxchzed.mobiledive.ui.common.Note
import dev.rainxchzed.mobiledive.ui.common.Section
import dev.rainxchzed.mobiledive.ui.common.text

@Composable
fun ProviderForm(state: SettingsState, onAction: (SettingsAction) -> Unit, showDataNote: Boolean = true) {
    Column(verticalArrangement = Arrangement.spacedBy(28.dp)) {
        Section(stringResource(R.string.provider)) {
            ProviderPicker(state.saved.provider, onAction)
            if (showDataNote) Note(stringResource(R.string.provider_data_note))
        }
        if (state.saved.provider == Provider.OPENAI_COMPATIBLE) ServerFields(state, onAction)
        KeyField(state, onAction)
        if (state.saved.provider == Provider.ANTHROPIC) ModelPicker(state.saved.anthropicModel, onAction)
        TestRow(state, onAction)
    }
}

@Composable
private fun ProviderPicker(selected: Provider, onAction: (SettingsAction) -> Unit) {
    val labels = mapOf(
        Provider.ANTHROPIC to stringResource(R.string.provider_anthropic),
        Provider.OPENAI_COMPATIBLE to stringResource(R.string.provider_compatible),
    )
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        Provider.entries.forEachIndexed { index, provider ->
            SegmentedButton(
                selected = provider == selected,
                onClick = { onAction(SettingsAction.OnProviderClick(provider)) },
                shape = SegmentedButtonDefaults.itemShape(index, Provider.entries.size),
            ) { Text(labels.getValue(provider), maxLines = 1) }
        }
    }
}

@Composable
private fun ServerFields(state: SettingsState, onAction: (SettingsAction) -> Unit) {
    OutlinedTextField(
        value = state.urlInput,
        onValueChange = { onAction(SettingsAction.OnUrlChange(it)) },
        label = { Text(stringResource(R.string.base_url)) },
        placeholder = { Text(stringResource(R.string.base_url_hint)) },
        supportingText = {
            Text(stringResource(if (state.urlInvalid) R.string.base_url_invalid else R.string.base_url_note))
        },
        isError = state.urlInvalid,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = state.modelInput,
        onValueChange = { onAction(SettingsAction.OnModelChange(it)) },
        label = { Text(stringResource(R.string.model_name)) },
        supportingText = { Text(stringResource(R.string.model_name_note)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth(),
    )
    if (state.suggestsModel) ModelSuggestion(onAction)
}

@Composable
private fun ModelSuggestion(onAction: (SettingsAction) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Note(stringResource(R.string.model_suggestion_note))
        FilledTonalButton(onClick = { onAction(SettingsAction.OnModelChange(OpenAiCompatibleClient.DEEPSEEK)) }) {
            Text(stringResource(R.string.model_suggestion))
        }
    }
}

@Composable
private fun KeyField(state: SettingsState, onAction: (SettingsAction) -> Unit) {
    val note = when {
        state.keySaved -> R.string.api_key_saved
        state.saved.provider == Provider.OPENAI_COMPATIBLE -> R.string.api_key_optional
        else -> R.string.api_key_missing
    }
    Column {
        OutlinedSecureTextField(
            state = state.keyField,
            label = { Text(stringResource(R.string.api_key)) },
            supportingText = { Text(stringResource(note)) },
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done,
            ),
            onKeyboardAction = { closeKeyboard ->
                onAction(SettingsAction.OnSaveKeyClick)
                closeKeyboard()
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.align(Alignment.End)) {
            if (state.keySaved) {
                TextButton(onClick = { onAction(SettingsAction.OnRemoveKeyClick) }) {
                    Text(stringResource(R.string.remove_key), color = MaterialTheme.colorScheme.error)
                }
            }
            TextButton(
                onClick = { onAction(SettingsAction.OnSaveKeyClick) },
                enabled = state.keyInput.isNotBlank(),
            ) { Text(stringResource(R.string.save_key)) }
        }
    }
}

@Composable
private fun ModelPicker(selected: String, onAction: (SettingsAction) -> Unit) {
    Section(stringResource(R.string.model)) {
        Column(Modifier.selectableGroup()) {
            ModelRow(R.string.model_sonnet, R.string.model_sonnet_note, selected == AnthropicClient.SONNET) {
                onAction(SettingsAction.OnAnthropicModelClick(AnthropicClient.SONNET))
            }
            ModelRow(R.string.model_haiku, R.string.model_haiku_note, selected == AnthropicClient.HAIKU) {
                onAction(SettingsAction.OnAnthropicModelClick(AnthropicClient.HAIKU))
            }
        }
    }
}

@Composable
private fun ModelRow(name: Int, note: Int, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Column {
            Text(stringResource(name), style = MaterialTheme.typography.bodyLarge)
            Note(stringResource(note))
        }
    }
}

@Composable
private fun TestRow(state: SettingsState, onAction: (SettingsAction) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FilledTonalButton(onClick = { onAction(SettingsAction.OnTestClick) }, enabled = state.canTest) {
            if (state.testing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(
                text = stringResource(if (state.testing) R.string.testing else R.string.test_connection),
                modifier = Modifier.padding(start = if (state.testing) 8.dp else 0.dp),
            )
        }
        val resources = LocalResources.current
        when (val result = state.testResult) {
            is ConnectionResult.Works -> Text(stringResource(R.string.test_ok, result.tokens))
            ConnectionResult.NoToolUse -> ErrorText(stringResource(R.string.test_no_tools))
            is ConnectionResult.Failed -> ErrorText(result.error.text(resources))
            null -> Unit
        }
    }
}

@Composable
private fun ErrorText(text: String) = Text(text, color = MaterialTheme.colorScheme.error)
