package dev.rainxchzed.mobiledive.ui.settings

import android.Manifest
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.rainxchzed.mobiledive.R
import dev.rainxchzed.mobiledive.ui.common.Note
import dev.rainxchzed.mobiledive.ui.common.Section
import dev.rainxchzed.mobiledive.ui.common.rememberPermission
import java.util.Locale

@Composable
fun VoiceForm(state: SettingsState, onAction: (SettingsAction) -> Unit) {
    Section(stringResource(R.string.voice)) {
        LanguageRow(state, onAction)
        VoiceRow(state, onAction)
        RateSlider(state.voice.rate, onChange = { onAction(SettingsAction.OnRateChange(it)) })
        val sample = stringResource(R.string.voice_sample)
        OutlinedButton(onClick = { onAction(SettingsAction.OnSampleClick(sample)) }, enabled = state.voices.isNotEmpty()) {
            Text(stringResource(R.string.voice_try))
        }
        // Older versions of Android have no way to tell the recognizer which names to expect.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ContactNames()
    }
}

@Composable
private fun ContactNames() {
    val contacts = rememberPermission(Manifest.permission.READ_CONTACTS)
    Note(stringResource(if (contacts.allowed) R.string.voice_contacts_on else R.string.voice_contacts_off))
    if (!contacts.allowed) OutlinedButton(onClick = contacts.ask) { Text(stringResource(R.string.voice_contacts_allow)) }
}

@Composable
private fun LanguageRow(state: SettingsState, onAction: (SettingsAction) -> Unit) {
    val device = stringResource(R.string.voice_language_device, Locale.getDefault().title())
    val languages = remember(state.languages) {
        state.languages.map { Choice(it, Locale.forLanguageTag(it).title()) }.sortedBy { it.title }
    }
    ChoiceRow(
        label = stringResource(R.string.voice_language_label),
        choices = listOf(Choice(null, device)) + languages,
        selected = state.voice.language,
        onPick = { onAction(SettingsAction.OnLanguagePick(it)) },
    )
}

@Composable
private fun VoiceRow(state: SettingsState, onAction: (SettingsAction) -> Unit) {
    if (state.voicesLoaded && state.voices.isEmpty()) return Note(stringResource(R.string.voice_none))
    val online = stringResource(R.string.voice_online)
    val voices = state.voices.mapIndexed { index, voice ->
        val number = stringResource(R.string.voice_name_number, index + 1)
        Choice(voice.name, "$number · ${voice.locale.displayCountry}", online.takeIf { voice.needsNetwork })
    }
    ChoiceRow(
        label = stringResource(R.string.voice_name_label),
        choices = listOf(Choice(null, stringResource(R.string.voice_name_auto))) + voices,
        selected = state.voice.voice,
        onPick = { onAction(SettingsAction.OnVoicePick(it)) },
    )
}

@Composable
private fun RateSlider(saved: Float, onChange: (Float) -> Unit) {
    val slider = remember(saved) { SliderState(saved, 14, 0.5f..2f) }
    Column {
        Text(stringResource(R.string.speech_rate, String.format(Locale.getDefault(), "%.1f", slider.value)))
        Slider(state = slider, onValueChange = { slider.value = it }, onValueChangeFinished = { onChange(slider.value) })
    }
}

private data class Choice(val value: String?, val title: String, val note: String? = null)

@Composable
private fun ChoiceRow(label: String, choices: List<Choice>, selected: String?, onPick: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val current = choices.firstOrNull { it.value == selected }?.title ?: selected.orEmpty()
    Column(
        modifier = Modifier.fillMaxWidth().clickable(role = Role.DropdownList) { open = true }.padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Note(current)
    }
    if (open) {
        ChoiceDialog(label, choices, selected, onDismiss = { open = false }) {
            open = false
            onPick(it)
        }
    }
}

@Composable
private fun ChoiceDialog(
    title: String,
    choices: List<Choice>,
    selected: String?,
    onDismiss: () -> Unit,
    onPick: (String?) -> Unit,
) {
    val first = choices.indexOfFirst { it.value == selected }.coerceAtLeast(0)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } },
        title = { Text(title) },
        text = {
            LazyColumn(state = rememberLazyListState(first)) {
                itemsIndexed(choices) { _, choice ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(choice.value == selected, role = Role.RadioButton) { onPick(choice.value) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RadioButton(selected = choice.value == selected, onClick = null)
                        Column {
                            Text(choice.title, style = MaterialTheme.typography.bodyLarge)
                            choice.note?.let { Note(it) }
                        }
                    }
                }
            }
        },
    )
}

private fun Locale.title(): String = getDisplayName(this).replaceFirstChar { it.titlecase(this) }
