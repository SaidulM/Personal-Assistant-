package com.personalassistant.ui.voice

import org.junit.Assert.*
import org.junit.Test

class WakePhraseTest {
    @Test fun matchesDefaultBengaliAndExtractsQuery() {
        assertEquals("কেমন আছো", WakePhrase.extract("হেই নোভা কেমন আছো", "Nova"))
        assertEquals("", WakePhrase.extract("Nova", "Nova"))
    }
    @Test fun supportsCustomBengaliNameAndAvoidsSubstringFalsePositive() {
        assertEquals("আজ কি বার", WakePhrase.extract("রবি আজ কি বার", "রবি"))
        assertNull(WakePhrase.extract("renovate the room", "Nova"))
    }
}
