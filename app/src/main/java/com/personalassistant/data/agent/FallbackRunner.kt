package com.personalassistant.data.agent

import com.personalassistant.data.api.ProviderException
import kotlinx.coroutines.CancellationException

/** Ordered fallbacks. A provider is promoted after 3 failed calls before a reply starts. */
class FallbackRunner {
    suspend fun <T> run(
        providers: List<String>,
        keysFor: (String) -> List<String>,
        onPromote: suspend (String) -> Unit,
        startAt: suspend (String) -> Int = { 0 },
        onKeyFailure: suspend (String, Int) -> Unit = { _, _ -> },
        attempt: suspend (String, String) -> T
    ): T {
        var last: ProviderException? = null
        for ((providerIndex, provider) in providers.withIndex()) {
            val keys = keysFor(provider)
            if (keys.isEmpty()) continue
            val offset = startAt(provider).coerceAtLeast(0) % keys.size
            for (n in 0 until 3) {
                val index = (offset + n) % keys.size
                try {
                    val result = attempt(provider, keys[index])
                    if (providerIndex > 0) onPromote(provider)
                    return result
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ProviderException) {
                    // Never replay if any part of the answer reached the user.
                    if (e.partialResponse) throw e
                    if (e.skipProvider) { last = e; break }
                    if (!e.retryable) throw e
                    last = e
                    onKeyFailure(provider, (index + 1) % keys.size)
                }
            }
        }
        throw last ?: ProviderException("No configured fallback provider. Add an API key in Settings.")
    }
}
