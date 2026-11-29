package com.personalassistant.ui.voice

/** Returns null if not heard, or the text after the wake phrase (possibly empty). */
object WakePhrase {
    fun extract(heard: String, agentName: String): String? {
        val name = agentName.trim()
        if (name.isEmpty()) return null
        val aliases = if (name.equals("Nova", ignoreCase = true)) listOf(name, "নোভা", "নভা") else listOf(name)
        val match = aliases.mapNotNull { phrase ->
            Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(phrase) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE).find(heard)
        }.minByOrNull { it.range.first } ?: return null
        return heard.substring(match.range.last + 1).trim(' ', ',', '.', '!', '?', '।', ':')
    }
}
