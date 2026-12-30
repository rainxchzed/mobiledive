package dev.rainxchzed.mobiledev.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dev.rainxchzed.mobiledev.llm.AnthropicClient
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
    val savedKeys: Set<Provider> = emptySet(),
) {
    companion object {
        const val DEFAULT_MAX_STEPS = 25
    }
}

class SettingsRepository(private val store: DataStore<Preferences>, private val vault: KeyVault) {
    val settings: Flow<AgentSettings> = store.data.map(::read).distinctUntilChanged()

    suspend fun setProvider(provider: Provider) = put(PROVIDER, provider.name)

    suspend fun setAnthropicModel(model: String) = put(ANTHROPIC_MODEL, model)

    suspend fun setCompatibleUrl(url: String) = put(COMPATIBLE_URL, url)

    suspend fun setCompatibleModel(model: String) = put(COMPATIBLE_MODEL, model)

    suspend fun setMaxSteps(steps: Int) = put(MAX_STEPS, steps)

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
            savedKeys = Provider.entries.filterTo(mutableSetOf()) { keyOf(it) in stored },
        )
    }

    private companion object {
        val PROVIDER = stringPreferencesKey("provider")
        val ANTHROPIC_MODEL = stringPreferencesKey("anthropic_model")
        val COMPATIBLE_URL = stringPreferencesKey("compatible_url")
        val COMPATIBLE_MODEL = stringPreferencesKey("compatible_model")
        val MAX_STEPS = intPreferencesKey("max_steps")

        fun keyOf(provider: Provider) = stringPreferencesKey("sealed_key_${provider.name.lowercase()}")
    }
}
