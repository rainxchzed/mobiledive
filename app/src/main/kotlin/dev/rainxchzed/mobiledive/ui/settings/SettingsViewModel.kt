package dev.rainxchzed.mobiledive.ui.settings

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.rainxchzed.mobiledive.data.AgentSettings
import dev.rainxchzed.mobiledive.data.Provider
import dev.rainxchzed.mobiledive.data.SettingsRepository
import dev.rainxchzed.mobiledive.data.VoiceSettings
import dev.rainxchzed.mobiledive.llm.BaseUrl
import dev.rainxchzed.mobiledive.llm.ConnectionResult
import dev.rainxchzed.mobiledive.llm.ConnectionTest
import dev.rainxchzed.mobiledive.llm.OpenAiCompatibleClient
import dev.rainxchzed.mobiledive.safety.SafetyRules
import dev.rainxchzed.mobiledive.voice.RecognitionLanguages
import dev.rainxchzed.mobiledive.voice.Speaker
import dev.rainxchzed.mobiledive.voice.VoiceOption
import io.ktor.http.Url
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsState(
    val saved: AgentSettings = AgentSettings(),
    val keyField: TextFieldState = TextFieldState(),
    val urlInput: String = "",
    val modelInput: String = "",
    val testing: Boolean = false,
    val testResult: ConnectionResult? = null,
    val voice: VoiceSettings = VoiceSettings(),
    val languages: List<String> = emptyList(),
    val voices: List<VoiceOption> = emptyList(),
    val voicesLoaded: Boolean = false,
    val safety: SafetyRules = SafetyRules(),
) {
    val keyInput: String get() = keyField.text.toString()
    val keySaved: Boolean get() = saved.provider in saved.savedKeys
    val urlInvalid: Boolean get() = urlInput.isNotBlank() && BaseUrl.normalize(urlInput) == null
    val suggestsModel: Boolean get() = BaseUrl.isOpenRouter(urlInput) && modelInput.trim() != OpenAiCompatibleClient.DEEPSEEK
    val canTest: Boolean
        get() = !testing && when (saved.provider) {
            Provider.ANTHROPIC -> keySaved || keyInput.isNotBlank()
            Provider.OPENAI_COMPATIBLE -> BaseUrl.normalize(urlInput) != null && modelInput.isNotBlank()
        }
}

sealed interface SettingsAction {
    data class OnProviderClick(val provider: Provider) : SettingsAction
    data object OnSaveKeyClick : SettingsAction
    data object OnRemoveKeyClick : SettingsAction
    data class OnAnthropicModelClick(val model: String) : SettingsAction
    data class OnUrlChange(val value: String) : SettingsAction
    data class OnModelChange(val value: String) : SettingsAction
    data class OnMaxStepsChange(val steps: Int) : SettingsAction
    data class OnTokenBudgetChange(val tokens: Int) : SettingsAction
    data object OnTestClick : SettingsAction
    data class OnLanguagePick(val tag: String?) : SettingsAction
    data class OnVoicePick(val name: String?) : SettingsAction
    data class OnRateChange(val rate: Float) : SettingsAction
    data class OnSampleClick(val text: String) : SettingsAction
    data class OnRiskyWordsSave(val words: List<String>) : SettingsAction
    data object OnRiskyWordsReset : SettingsAction
    data object OnLocalNetworkAnswer : SettingsAction
}

sealed interface SettingsEvent {
    data object AskForLocalNetwork : SettingsEvent
}

class SettingsViewModel(
    private val settings: SettingsRepository,
    private val connectionTest: ConnectionTest,
    private val speaker: Speaker,
    private val recognitionLanguages: RecognitionLanguages,
) : ViewModel() {
    private val _state = MutableStateFlow(SettingsState())
    val state = _state.asStateFlow()

    private val _events = Channel<SettingsEvent>()
    val events = _events.receiveAsFlow()

    init {
        viewModelScope.launch {
            val first = settings.settings.first()
            _state.update { it.copy(saved = first, urlInput = first.compatibleUrl, modelInput = first.compatibleModel) }
        }
        settings.settings.onEach { saved -> _state.update { it.copy(saved = saved) } }.launchIn(viewModelScope)
        settings.safety.onEach { safety -> _state.update { it.copy(safety = safety) } }.launchIn(viewModelScope)
        settings.voice.onEach(::onVoiceSettings).launchIn(viewModelScope)
        viewModelScope.launch {
            val languages = recognitionLanguages.supported()
            _state.update { it.copy(languages = languages.distinct()) }
        }
    }

    fun onAction(action: SettingsAction) {
        when (action) {
            is SettingsAction.OnProviderClick -> {
                state.value.keyField.clearText()
                _state.update { it.copy(testResult = null) }
                save { setProvider(action.provider) }
            }
            SettingsAction.OnSaveKeyClick -> viewModelScope.launch { saveTypedKey() }
            SettingsAction.OnRemoveKeyClick -> {
                _state.update { it.copy(testResult = null) }
                save { deleteKey(state.value.saved.provider) }
            }
            is SettingsAction.OnAnthropicModelClick -> {
                _state.update { it.copy(testResult = null) }
                save { setAnthropicModel(action.model) }
            }
            is SettingsAction.OnUrlChange -> {
                _state.update { it.copy(urlInput = action.value, testResult = null) }
                save { setCompatibleUrl(BaseUrl.normalize(action.value).orEmpty()) }
            }
            is SettingsAction.OnModelChange -> {
                _state.update { it.copy(modelInput = action.value, testResult = null) }
                save { setCompatibleModel(action.value.trim()) }
            }
            is SettingsAction.OnMaxStepsChange -> save { setMaxSteps(action.steps) }
            is SettingsAction.OnTokenBudgetChange -> save { setTokenBudget(action.tokens) }
            SettingsAction.OnTestClick -> onTestClick()
            is SettingsAction.OnLanguagePick -> save { setVoiceLanguage(action.tag) }
            is SettingsAction.OnVoicePick -> save { setVoice(action.name) }
            is SettingsAction.OnRateChange -> save { setSpeechRate(action.rate) }
            is SettingsAction.OnSampleClick -> {
                speaker.stop()
                speaker.say(action.text)
            }
            is SettingsAction.OnRiskyWordsSave -> save { setRiskyWords(action.words) }
            SettingsAction.OnRiskyWordsReset -> save { setRiskyWords(null) }
            SettingsAction.OnLocalNetworkAnswer -> test()
        }
    }

    private suspend fun onVoiceSettings(voice: VoiceSettings) {
        _state.update { it.copy(voice = voice) }
        val voices = speaker.voices(voice.locale())
        _state.update { it.copy(voices = voices, voicesLoaded = true) }
    }

    private fun save(change: suspend SettingsRepository.() -> Unit) {
        viewModelScope.launch { settings.change() }
    }

    private suspend fun saveTypedKey() {
        val typed = state.value.keyInput
        if (typed.isBlank()) return
        settings.saveKey(state.value.saved.provider, typed)
        state.value.keyField.clearText()
        _state.update { it.copy(testResult = null) }
    }

    private fun onTestClick() {
        val url = BaseUrl.normalize(state.value.urlInput)
        val needsLocalNetwork = state.value.saved.provider == Provider.OPENAI_COMPATIBLE &&
            url != null && BaseUrl.isLocalNetwork(Url(url).host)
        if (needsLocalNetwork) viewModelScope.launch { _events.send(SettingsEvent.AskForLocalNetwork) } else test()
    }

    private fun test() {
        viewModelScope.launch {
            _state.update { it.copy(testing = true, testResult = null) }
            saveTypedKey()
            val result = connectionTest.run()
            _state.update { it.copy(testing = false, testResult = result) }
        }
    }
}
