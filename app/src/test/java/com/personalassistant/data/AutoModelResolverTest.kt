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

    @Test fun paidAutoRequiresExplicitOptInAndUsesAvailableCuratedBest() {
        val p = ProviderCatalog.byId("gemini")!!
        val models = listOf("gemini-3.8-flash", "gemini-2.5-pro", "gemini-2.5-flash")
        assertEquals("gemini-2.5-flash", AutoModelResolver.resolve(p, models))
        assertEquals("gemini-3.8-flash", AutoModelResolver.resolve(p, models, paidOptIn = true))
    }
    @Test fun paidOnlyProviderIsNotAutoSelectedWithoutConsent() {
        val p = ProviderCatalog.byId("openai")!!
        assertEquals(AutoModelResolver.NO_KNOWN_MODEL, AutoModelResolver.resolve(p, listOf("gpt-4.1")))
        assertEquals("gpt-4.1", AutoModelResolver.resolve(p, listOf("gpt-4.1"), true))
    }
    @Test fun recommendationsExcludeUnavailableAndUnknownIds() {
        val p = ProviderCatalog.byId("gemini")!!
        assertEquals(listOf("gemini-2.5-flash", "gemini-2.5-pro"),
            AutoModelResolver.recommended(p, listOf("image-only", "gemini-2.5-pro", "gemini-2.5-flash")))
    }

    @Test fun oldCachedPaidModelIsNotConsideredFree() {
        val openai = ProviderCatalog.byId("openai")!!
        assertFalse(AutoModelResolver.isKnownFree(openai, "gpt-4.1"))
        assertFalse(AutoModelResolver.isKnownFree(openai, null))
        val router = ProviderCatalog.byId("openrouter")!!
        assertTrue(AutoModelResolver.isKnownFree(router, "vendor/chat:free"))
        assertFalse(AutoModelResolver.isKnownFree(router, "vendor/chat"))
    }
}
