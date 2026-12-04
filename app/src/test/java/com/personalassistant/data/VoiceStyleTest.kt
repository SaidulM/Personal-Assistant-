package com.personalassistant.data

import com.personalassistant.ui.voice.SpeechChunks
import com.personalassistant.ui.voice.VoiceStyles
import org.junit.Assert.*
import org.junit.Test

class VoiceStyleTest {
    @Test fun fourDifferentPresetsAndSafeDefault() {
        assertEquals(4, VoiceStyles.all.size)
        assertEquals(4, VoiceStyles.all.map { it.pitch }.distinct().size)
        assertEquals("natural", VoiceStyles.byId("missing").id)
    }
    @Test fun splitsLongTextWithoutLosingCharactersOrBreakingSurrogates() {
        val text = "hello 😀 world ".repeat(200)
        val chunks = SpeechChunks.split(text, 40)
        assertEquals(text, chunks.joinToString(""))
        assertTrue(chunks.all { it.length <= 40 })
        assertTrue(chunks.all { !Character.isHighSurrogate(it.last()) && !Character.isLowSurrogate(it.first()) })
    }
}
