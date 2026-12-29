package com.inyogeshwar.agentmt.agent

import com.inyogeshwar.agentmt.data.db.MessageEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenUsageTest {
    private fun m(id: Long, role: String, text: String = "x", i: Long = 0, o: Long = 0, model: String? = null) =
        MessageEntity(id = id, sessionId = "s", role = role, text = text, createdAt = id, inputTokens = i, outputTokens = o, model = model)

    @Test fun turnSumsAssistantCallsBackToUser() {
        val rows = listOf(m(1, "user"), m(2, "assistant", i = 100, o = 10, model = "a"), m(3, "tool"), m(4, "assistant", i = 150, o = 20, model = "a"))
        val t = TokenUsage.turnAt(rows, 3)!!
        assertEquals(250, t.input); assertEquals(30, t.output); assertEquals(2, t.calls)
        assertNull(TokenUsage.turnAt(rows, 0))
    }

    @Test fun shortFormats() {
        assertEquals("999", TokenUsage.short(999))
        assertEquals("1.5k", TokenUsage.short(1500))
        assertEquals("2k", TokenUsage.short(2000))
    }

    @Test fun contextUsesMeasuredInputWhenAvailable() {
        val rows = listOf(m(1, "user", "hello there"), m(2, "assistant", "hi", i = 5000, o = 50))
        val c = TokenUsage.context(rows, 10_000)
        assertTrue(c.measured); assertEquals(5050, c.used)
        assertEquals(0.505f, c.fraction!!, 0.001f)
    }
}
