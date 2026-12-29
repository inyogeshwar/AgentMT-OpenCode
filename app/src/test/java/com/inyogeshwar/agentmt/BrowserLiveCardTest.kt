package com.inyogeshwar.agentmt

import com.inyogeshwar.agentmt.feature.chat.ChatItem
import com.inyogeshwar.agentmt.feature.chat.browserUsedThisTurn
import com.inyogeshwar.agentmt.feature.chat.isBrowserTool
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The live browser card shows only for the turn that used the browser. */
class BrowserLiveCardTest {
    private fun step(name: String) = ChatItem.ToolStep("k$name", name, "{}", null, null)

    @Test fun browserAndExtensionToolsCount() {
        assertTrue(isBrowserTool("browser"))
        assertTrue(isBrowserTool("browser_read"))
        assertTrue(isBrowserTool("ext__zip-1-notes__save"))
        assertFalse(isBrowserTool("run_command"))
    }

    @Test fun onlyTheCurrentTurnCounts() {
        val earlier = listOf(ChatItem.User("u1", "open github"), step("browser"), ChatItem.Assistant("a1", "done"))
        assertTrue(browserUsedThisTurn(earlier))
        val next = earlier + ChatItem.User("u2", "now fix the test") + step("run_command")
        assertFalse(browserUsedThisTurn(next))
        val grouped = next + ChatItem.Activity("act", listOf(step("read_file"), step("browser_read")))
        assertTrue(browserUsedThisTurn(grouped))
    }
}
