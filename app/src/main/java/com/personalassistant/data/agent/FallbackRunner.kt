package com.personalassistant.data.agent

import com.personalassistant.data.api.ProviderException
import kotlinx.coroutines.CancellationException

/** Ordered fallbacks. A provider is promoted after 3 failed calls before a reply starts. */
class FallbackRunner {
    suspend fun <T> run(
        providers: List<String>,
        keysFor: (String) -> List<String>,
        onPromote: suspend (String) -> Unit,
        attempt: suspend (String, String) -> T
    ): T {
        var last: ProviderException? = null
        for ((providerIndex, provider) in providers.withIndex()) {
            val keys = keysFor(provider)
            if (keys.isEmpty()) continue
            if (providerIndex > 0) onPromote(provider)
            repeat(3) { n ->
                try {
                    return attempt(provider, keys[n % keys.size])
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ProviderException) {
                    // Never replay if any part of the answer reached the user.
                    if (e.partialResponse) throw e
                    last = e
                }
            }
        }
        throw last ?: ProviderException("No configured fallback provider. Add an API key in Settings.")
    }
}
