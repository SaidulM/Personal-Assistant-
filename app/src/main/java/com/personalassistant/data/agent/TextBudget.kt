package com.personalassistant.data.agent

/** Truncation must not split UTF-16 surrogate pairs (for example emoji). */
object TextBudget {
    fun clipMiddle(text: String, head: Int, tail: Int, marker: String): String {
        if (text.length <= head + tail) return text
        var end = head.coerceIn(0, text.length)
        var start = (text.length - tail).coerceIn(end, text.length)
        if (end > 0 && end < text.length && Character.isHighSurrogate(text[end - 1]) && Character.isLowSurrogate(text[end])) end--
        if (start > 0 && start < text.length && Character.isHighSurrogate(text[start - 1]) && Character.isLowSurrogate(text[start])) start++
        return text.substring(0, end) + marker + text.substring(start)
    }

    fun window(text: String, from: Int, length: Int): String {
        var start = from.coerceIn(0, text.length)
        if (start > 0 && start < text.length && Character.isHighSurrogate(text[start - 1]) && Character.isLowSurrogate(text[start])) start--
        var end = (start + length).coerceAtMost(text.length)
        if (end > start && end < text.length && Character.isHighSurrogate(text[end - 1]) && Character.isLowSurrogate(text[end])) end--
        return (if (start > 0) "…" else "") + text.substring(start, end) + (if (end < text.length) "…" else "")
    }
}
