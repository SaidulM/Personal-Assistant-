package com.personalassistant.ui.voice

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class VoiceCaptureTest {
    @Test fun detectsSpeechThenSilence() {
        val gate = VoiceActivityGate()
        val quiet = ShortArray(1600)
        val loud = ShortArray(1600) { 2000 }
        repeat(5) { assertFalse(gate.feed(quiet, quiet.size)) }
        repeat(3) { assertFalse(gate.feed(loud, loud.size)) }
        assertTrue(gate.started)
        repeat(11) { assertFalse(gate.feed(quiet, quiet.size)) }
        assertTrue(gate.feed(quiet, quiet.size))
    }
    @Test fun wavHeaderIs16KhzPcmAndDataLengthIsCorrect() {
        val audio = PcmWave.encode(byteArrayOf(1, 2, 3, 4))
        val header = ByteBuffer.wrap(audio).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF", String(audio.copyOfRange(0, 4)))
        assertEquals(40, header.getInt(4)); assertEquals(16000, header.getInt(24)); assertEquals(4, header.getInt(40))
    }
    @Test fun speechRequestUsesWhisperLanguageAndNeverSendsToTextEndpoint() = runTest {
        val server = MockWebServer(); server.start()
        try {
            server.enqueue(MockResponse().setBody("""{"text":"আমি বাংলায় কথা বলি"}"""))
            val client = GroqTranscriber(server.url("/openai/v1/audio/transcriptions").toString())
            assertEquals("আমি বাংলায় কথা বলি", client.transcribe("test-key", PcmWave.encode(byteArrayOf(0, 0)), "bn-IN"))
            val req = server.takeRequest()
            assertEquals("/openai/v1/audio/transcriptions", req.path)
            assertEquals("Bearer test-key", req.getHeader("Authorization"))
            val body = req.body.readUtf8()
            assertTrue(body.contains("whisper-large-v3")); assertTrue(body.contains("bn")); assertTrue(body.contains("audio/wav"))
        } finally { server.shutdown() }
    }
    @Test fun failedSpeechRequestDoesNotReplayOrLeakErrorBody() = runTest {
        val server = MockWebServer(); server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(429).setBody("secret"))
            val client = GroqTranscriber(server.url("/").toString())
            try { client.transcribe("key", ByteArray(10), "bn-IN"); fail("expected error") }
            catch (e: IllegalStateException) { assertTrue(e.message!!.contains("429")); assertFalse(e.message!!.contains("secret")) }
            assertEquals(1, server.requestCount)
        } finally { server.shutdown() }
    }
}
