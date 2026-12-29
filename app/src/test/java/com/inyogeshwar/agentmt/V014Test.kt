package com.inyogeshwar.agentmt

import com.inyogeshwar.agentmt.feature.chat.ChatItem
import com.inyogeshwar.agentmt.feature.chat.ChatViewModel
import com.inyogeshwar.agentmt.feature.chat.activityLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class V014Test {
    private fun step(k: String, t0: Long, t1: Long, st: String? = "ok") = ChatItem.ToolStep(k, "read_file", "{}", "x", st, t0, t1)

    @Test fun consecutiveToolStepsFoldIntoOneActivity() {
        val items = listOf(ChatItem.User("u1", "hi"), step("t1_0", 1000, 2000), step("t1_1", 1000, 3000), step("t2_0", 4000, 13_500),
            ChatItem.Assistant("a3", "done"), step("t4_0", 1, 2))
        val out = ChatViewModel.groupActivity(items)
        assertEquals(4, out.size)
        val a = out[1] as ChatItem.Activity
        assertEquals(3, a.steps.size); assertEquals(2, a.thoughts); assertEquals(12_500, a.durationMs)
        assertEquals("Worked 12s · 3 tool calls · 2 steps", activityLabel(a, active = false))
        assertTrue(out[3] is ChatItem.ToolStep) // a lone step is not wrapped
    }

    @Test fun browserAuthPopupsAndGoogleRejection() {
        val B = com.inyogeshwar.agentmt.feature.browser.BrowserController
        assertTrue(B.isAuthUrl("https://accounts.google.com/o/oauth2/v2/auth?client_id=x"))
        assertTrue(B.isAuthUrl("https://github.com/login/oauth/authorize?x=1"))
        assertTrue(B.isAuthUrl("https://www.facebook.com/v19.0/dialog/oauth?x"))
        assertTrue(B.isAuthUrl("https://example.com/auth/callback"))
        assertTrue(!B.isAuthUrl("https://example.com/blog/how-to-login-faster"))
        assertTrue(!B.isAuthUrl("https://news.ycombinator.com/item?id=1"))
        assertTrue(B.isGoogleRejected("https://accounts.google.com/v3/signin/rejected?continue=x"))
        assertTrue(!B.isGoogleRejected("https://accounts.google.com/v3/signin/identifier"))
    }
}
