package com.personalassistant.data

import com.personalassistant.data.api.AutoModelResolver
import com.personalassistant.data.api.ProviderCatalog
import org.junit.Assert.*
import org.junit.Test

class AutoModelResolverTest {
    @Test fun choosesAvailableKnownFreeInsteadOfUnavailableDefault() {
        val provider = ProviderCatalog.byId("groq")!!
        assertEquals("llama-3.1-8b-instant", AutoModelResolver.resolve(provider, listOf("llama-3.1-8b-instant")))
    }
    @Test fun neverSilentlySwitchesToUnknownPaidModel() {
        val provider = ProviderCatalog.byId("groq")!!
        assertEquals(AutoModelResolver.NO_KNOWN_MODEL, AutoModelResolver.resolve(provider, listOf("unknown-model")))
    }
    @Test fun supportsDiscoveredOpenRouterFreeModel() {
        val provider = ProviderCatalog.byId("openrouter")!!
        assertEquals("new/example:free", AutoModelResolver.resolve(provider, listOf("new/example:free")))
    }
    @Test fun unavailableDiscoveryUsesCatalogFallback() {
        assertNull(AutoModelResolver.resolve(ProviderCatalog.byId("gemini")!!, emptyList()))
    }
    @Test fun paidProvidersDontChooseUnlistedDefault() {
        assertEquals(AutoModelResolver.NO_KNOWN_MODEL, AutoModelResolver.resolve(ProviderCatalog.byId("openai")!!, listOf("gpt-other")))
    }
}
