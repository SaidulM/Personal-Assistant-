package com.personalassistant.data.attachment

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/** Explicit text attachments only. Never silently truncate or upload binary data. */
object AttachmentText {
    const val MAX_BYTES = 64 * 1024
    fun read(input: InputStream): String {
        val bytes = input.use { stream ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            while (out.size() <= MAX_BYTES) {
                val count = stream.read(buffer, 0, minOf(buffer.size, MAX_BYTES + 1 - out.size()))
                if (count < 0) break
                if (count == 0) continue
                out.write(buffer, 0, count)
            }
            out.toByteArray()
        }
        require(bytes.size <= MAX_BYTES) { "File is larger than 64 KB." }
        require(bytes.none { it == 0.toByte() }) { "Only UTF-8 text files are supported." }
        return try {
            StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: Exception) {
            throw IllegalArgumentException("Only UTF-8 text files are supported.")
        }
    }
}
