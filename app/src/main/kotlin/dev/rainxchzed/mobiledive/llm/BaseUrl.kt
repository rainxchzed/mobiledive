package dev.rainxchzed.mobiledive.llm

import io.ktor.http.URLParserException
import io.ktor.http.Url

object BaseUrl {
    private val hasScheme = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")

    // Returns a clean base URL, or null if the address is unusable or would send the key unencrypted off the network.
    fun normalize(raw: String): String? {
        val trimmed = raw.trim().trimEnd('/').removeSuffix("/chat/completions").trimEnd('/')
        if (trimmed.isEmpty() || !hasScheme.containsMatchIn(trimmed)) return null
        val url = try {
            Url(trimmed)
        } catch (_: URLParserException) {
            return null
        }
        val safe = when (url.protocol.name) {
            "https" -> true
            "http" -> isLocal(url.host)
            else -> false
        }
        return trimmed.takeIf { safe && url.host.isNotBlank() && url.user == null }
    }

    fun isOpenRouter(raw: String): Boolean =
        normalize(raw)?.let { ".${Url(it).host}".endsWith(".openrouter.ai", ignoreCase = true) } ?: false

    fun isLocal(host: String): Boolean = isLoopback(host) || isLocalNetwork(host)

    fun isLoopback(host: String): Boolean = host == "localhost" || host == "[::1]" || octets(host)?.first() == 127

    fun isLocalNetwork(host: String): Boolean {
        if (host.endsWith(".local", ignoreCase = true)) return true
        val (a, b) = octets(host) ?: return false
        return a == 10 || (a == 192 && b == 168) || (a == 172 && b in 16..31) || (a == 169 && b == 254)
    }

    private fun octets(host: String): List<Int>? =
        host.split('.').map { it.toIntOrNull() ?: return null }.takeIf { it.size == 4 && it.all { part -> part in 0..255 } }
}
