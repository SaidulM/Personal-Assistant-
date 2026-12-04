package com.personalassistant.ui.voice

data class VoiceStyle(val id: String, val label: String, val pitch: Float, val rate: Float)

/** Pitch/rate presets for the selected device TTS voice, not bundled human voices. */
object VoiceStyles {
    val all = listOf(
        VoiceStyle("natural", "Natural", 1.0f, 1.0f),
        VoiceStyle("warm", "Warm", 0.85f, 0.95f),
        VoiceStyle("clear", "Clear", 1.1f, 0.95f),
        VoiceStyle("bright", "Bright", 1.25f, 1.05f)
    )
    fun byId(id: String): VoiceStyle = all.firstOrNull { it.id == id } ?: all.first()
}

object SpeechChunks {
    fun split(text: String, limit: Int): List<String> {
        require(limit >= 2)
        if (text.isBlank()) return emptyList()
        val out = mutableListOf<String>()
        var start = 0
        while (start < text.length) {
            var end = minOf(start + limit, text.length)
            if (end < text.length && Character.isHighSurrogate(text[end - 1]) && Character.isLowSurrogate(text[end])) end--
            if (end < text.length) {
                val boundary = text.lastIndexOf(' ', end - 1)
                if (boundary > start + limit / 2) end = boundary + 1
            }
            out.add(text.substring(start, end))
            start = end
        }
        return out
    }
}
