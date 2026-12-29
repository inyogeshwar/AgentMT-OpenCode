package com.inyogeshwar.agentmt.dev

import com.inyogeshwar.agentmt.diag.AppLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLogTest {
    @Test fun ringBufferCapsAndMasks() {
        AppLog.vault = null; AppLog.clear()
        repeat(AppLog.CAPACITY + 10) { AppLog.info("t", "e$it") }
        assertEquals(AppLog.CAPACITY, AppLog.entries.value.size)
        assertEquals("e10", AppLog.entries.value.first().message)
        val key = "ghp_" + "A1b2C3d4E5f6G7h8I9j0K1l2M3n4O5p6Q7r8"
        AppLog.error("tool", "failed with $key")
        val out = AppLog.export("AgentMT test", listOf("Installed" to listOf("git", "token $key")))
        assertFalse(out.contains(key)); assertTrue(out.contains("## Installed"))
        AppLog.clear()
    }
}
