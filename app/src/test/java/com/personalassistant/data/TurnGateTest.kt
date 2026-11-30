package com.personalassistant.data

import com.personalassistant.data.agent.TurnGate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class TurnGateTest {
    @Test fun voiceAndTextTurnsDoNotOverlap() = runTest {
        val gate = TurnGate()
        val release = CompletableDeferred<Unit>()
        val order = mutableListOf<String>()
        val first = async { gate.run { order.add("voice-start"); release.await(); order.add("voice-end") } }
        runCurrent()
        val second = async { gate.run { order.add("text") } }
        runCurrent()
        assertEquals(listOf("voice-start"), order)
        release.complete(Unit)
        first.await(); second.await()
        assertEquals(listOf("voice-start", "voice-end", "text"), order)
    }
    @Test fun cancellingQueuedTurnDoesNotBlockNextTurn() = runTest {
        val gate = TurnGate(); val release = CompletableDeferred<Unit>()
        val first = async { gate.run { release.await() } }; runCurrent()
        val waiting = async { gate.run { "should not run" } }; runCurrent()
        waiting.cancel(); release.complete(Unit); first.await()
        assertEquals("ok", gate.run { "ok" })
    }
}
