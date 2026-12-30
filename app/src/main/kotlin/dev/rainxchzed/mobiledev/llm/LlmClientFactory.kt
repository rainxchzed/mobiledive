package dev.rainxchzed.mobiledev.llm

import dev.rainxchzed.mobiledev.data.AgentSettings
import dev.rainxchzed.mobiledev.data.Provider
import dev.rainxchzed.mobiledev.data.SettingsRepository

class LlmClientFactory(private val http: LlmHttp, private val settings: SettingsRepository) {

    // Null means the chosen provider still misses a key, an address or a model.
    suspend fun create(config: AgentSettings): LlmClient? {
        val key = settings.readKey(config.provider).orEmpty()
        return when (config.provider) {
            Provider.ANTHROPIC -> if (key.isBlank()) null else AnthropicClient(http, key, config.anthropicModel)
            Provider.OPENAI_COMPATIBLE -> {
                val url = BaseUrl.normalize(config.compatibleUrl)
                if (url == null || config.compatibleModel.isBlank()) null
                else OpenAiCompatibleClient(http, url, key, config.compatibleModel)
            }
        }
    }
}
