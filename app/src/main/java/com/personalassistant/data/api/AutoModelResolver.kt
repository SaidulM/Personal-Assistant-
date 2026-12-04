package com.personalassistant.data.api

/** Curated suggestions, not a guarantee of entitlement, quality or price. */
object AutoModelResolver {
    const val NO_KNOWN_MODEL = "__none_available__"

    fun resolve(provider: Provider, liveIds: List<String>, paidOptIn: Boolean = false): String? {
        if (liveIds.isEmpty()) return null
        val available = liveIds.toSet()
        if (paidOptIn) {
            // Only choose a known chat model. Discovery does not prove account access.
            return provider.models.firstOrNull { it.id == provider.bestModelId && it.id in available }?.id
                ?: provider.models.firstOrNull { it.id in available }?.id
                ?: NO_KNOWN_MODEL
        }
        provider.bestFreeModel()?.let { if (it.id in available) return it.id }
        provider.models.firstOrNull { it.isFree && it.id in available }?.let { return it.id }
        if (provider.id == "openrouter") {
            liveIds.firstOrNull { it.endsWith(":free", ignoreCase = true) }?.let { return it }
        }
        return NO_KNOWN_MODEL
    }

    fun isKnownFree(provider: Provider, modelId: String?): Boolean = modelId != null &&
        (provider.modelById(modelId)?.isFree == true ||
            (provider.id == "openrouter" && modelId.endsWith(":free", ignoreCase = true)))

    fun recommended(provider: Provider, liveIds: List<String>): List<String> {
        val available = liveIds.toSet()
        return (listOfNotNull(provider.bestFreeModel()?.id, provider.bestModelId) + provider.models.map { it.id })
            .distinct().filter { it in available }
    }
}
