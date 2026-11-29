package com.personalassistant.data.api

/** Never silently choose a paid/unknown live model for a free-tier provider. */
object AutoModelResolver {
    const val NO_KNOWN_MODEL = "__none_available__"

    fun resolve(provider: Provider, liveIds: List<String>): String? {
        if (liveIds.isEmpty()) return null // Discovery unavailable: preserve catalog fallback.
        val available = liveIds.toSet()
        val free = provider.bestFreeModel()
        if (free != null) {
            if (free.id in available) return free.id
            provider.models.firstOrNull { it.isFree && it.id in available }?.let { return it.id }
            if (provider.id == "openrouter") {
                liveIds.firstOrNull { it.endsWith(":free", ignoreCase = true) }?.let { return it }
            }
            return NO_KNOWN_MODEL
        }
        // Providers without a known free tier: use only a listed known default.
        return if (provider.defaultModel().id in available) provider.defaultModel().id else NO_KNOWN_MODEL
    }
}
