package dev.rainxchzed.mobiledive.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import dev.rainxchzed.mobiledive.llm.AnthropicClient
import dev.rainxchzed.mobiledive.safety.RiskyWords
import dev.rainxchzed.mobiledive.safety.SafetyRules
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

enum class Provider { ANTHROPIC, OPENAI_COMPATIBLE }

data class AgentSettings(
    val provider: Provider = Provider.ANTHROPIC,
    val anthropicModel: String = AnthropicClient.SONNET,
    val compatibleUrl: String = "",
    val compatibleModel: String = "",
    val maxSteps: Int = DEFAULT_MAX_STEPS,
    val tokenBudget: Int = DEFAULT_TOKEN_BUDGET,
    val savedKeys: Set<Provider> = emptySet(),
) {
    companion object {
        const val DEFAULT_MAX_STEPS = 100
        const val DEFAULT_TOKEN_BUDGET = 500_000
    }
}

data class VoiceSettings(val language: String? = null, val voice: String? = null, val rate: Float = 1f) {
    // No saved language means the device language, and that can change at any time.
    fun locale(): Locale = language?.let(Locale::forLanguageTag) ?: Locale.getDefault()
}

class SettingsRepository(private val store: DataStore<Preferences>, private val vault: KeyVault) {
    val settings: Flow<AgentSettings> = store.data.map(::read).distinctUntilChanged()

    val voice: Flow<VoiceSettings> = store.data
        .map { VoiceSettings(it[VOICE_LANGUAGE], it[VOICE_NAME], it[SPEECH_RATE] ?: 1f) }
        .distinctUntilChanged()

    val safety: Flow<SafetyRules> = store.data.map {
        SafetyRules(
            words = it[RISKY_WORDS]?.lines()?.filter(String::isNotBlank) ?: RiskyWords.defaults,
            blocked = it[BLOCKED_APPS].orEmpty(),
            unblocked = it[UNBLOCKED_APPS].orEmpty(),
        )
    }.distinctUntilChanged()

    val setupDone: Flow<Boolean> = store.data.map { it[SETUP_DONE] ?: false }.distinctUntilChanged()

    suspend fun finishSetup() = put(SETUP_DONE, true)

    suspend fun setProvider(provider: Provider) = put(PROVIDER, provider.name)

    suspend fun setAnthropicModel(model: String) = put(ANTHROPIC_MODEL, model)

    suspend fun setCompatibleUrl(url: String) = put(COMPATIBLE_URL, url)

    suspend fun setCompatibleModel(model: String) = put(COMPATIBLE_MODEL, model)

    suspend fun setMaxSteps(steps: Int) = put(MAX_STEPS, steps)

    suspend fun setTokenBudget(tokens: Int) = put(TOKEN_BUDGET, tokens)

    // A voice belongs to a language, so changing the language goes back to the automatic voice.
    suspend fun setVoiceLanguage(tag: String?) {
        store.edit {
            it.remove(VOICE_NAME)
            if (tag == null) it.remove(VOICE_LANGUAGE) else it[VOICE_LANGUAGE] = tag
        }
    }

    suspend fun setVoice(name: String?) {
        store.edit { if (name == null) it.remove(VOICE_NAME) else it[VOICE_NAME] = name }
    }

    suspend fun setSpeechRate(rate: Float) = put(SPEECH_RATE, rate)

    // Null goes back to the built-in list.
    suspend fun setRiskyWords(words: List<String>?) {
        store.edit { if (words == null) it.remove(RISKY_WORDS) else it[RISKY_WORDS] = words.joinToString("\n") }
    }

    suspend fun setBlocked(packageName: String, blocked: Boolean) {
        store.edit {
            val (into, from) = if (blocked) BLOCKED_APPS to UNBLOCKED_APPS else UNBLOCKED_APPS to BLOCKED_APPS
            it[into] = it[into].orEmpty() + packageName
            it[from] = it[from].orEmpty() - packageName
        }
    }

    suspend fun saveKey(provider: Provider, key: String) {
        val sealed = withContext(Dispatchers.Default) { vault.encrypt(key.trim()) }
        put(keyOf(provider), sealed)
    }

    suspend fun deleteKey(provider: Provider) {
        store.edit { it.remove(keyOf(provider)) }
    }

    suspend fun readKey(provider: Provider): String? {
        val sealed = store.data.first()[keyOf(provider)] ?: return null
        return withContext(Dispatchers.Default) { vault.decrypt(sealed) }
    }

    private suspend fun <T> put(key: Preferences.Key<T>, value: T) {
        store.edit { it[key] = value }
    }

    private fun read(stored: Preferences): AgentSettings {
        val defaults = AgentSettings()
        return AgentSettings(
            provider = Provider.entries.firstOrNull { it.name == stored[PROVIDER] } ?: defaults.provider,
            anthropicModel = stored[ANTHROPIC_MODEL] ?: defaults.anthropicModel,
            compatibleUrl = stored[COMPATIBLE_URL] ?: defaults.compatibleUrl,
            compatibleModel = stored[COMPATIBLE_MODEL] ?: defaults.compatibleModel,
            maxSteps = stored[MAX_STEPS] ?: defaults.maxSteps,
            tokenBudget = stored[TOKEN_BUDGET] ?: defaults.tokenBudget,
            savedKeys = Provider.entries.filterTo(mutableSetOf()) { keyOf(it) in stored },
        )
    }

    private companion object {
        val PROVIDER = stringPreferencesKey("provider")
        val ANTHROPIC_MODEL = stringPreferencesKey("anthropic_model")
        val COMPATIBLE_URL = stringPreferencesKey("compatible_url")
        val COMPATIBLE_MODEL = stringPreferencesKey("compatible_model")
        val MAX_STEPS = intPreferencesKey("max_steps")
        val TOKEN_BUDGET = intPreferencesKey("token_budget")
        val VOICE_LANGUAGE = stringPreferencesKey("voice_language")
        val VOICE_NAME = stringPreferencesKey("voice_name")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val SETUP_DONE = booleanPreferencesKey("setup_done")
        val RISKY_WORDS = stringPreferencesKey("risky_words")
        val BLOCKED_APPS = stringSetPreferencesKey("blocked_apps")
        val UNBLOCKED_APPS = stringSetPreferencesKey("unblocked_apps")

        fun keyOf(provider: Provider) = stringPreferencesKey("sealed_key_${provider.name.lowercase()}")
    }
}
