package com.inyogeshwar.agentmt

import com.inyogeshwar.agentmt.agent.ToolGate
import com.inyogeshwar.agentmt.agent.tools.craftBlockedCommand
import com.inyogeshwar.agentmt.core.linux.SetupMarkers
import com.inyogeshwar.agentmt.feature.chat.stableCut
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.13: heavy tools only on request, small talk without tools, streaming markdown split. */
class ToolGateTest {
    private val all = listOf("read_file", "run_command", "web_search", "web_fetch", "browser", "browser_read",
        "install_browser_extension", "vps", "instabox_exec", "generate_image", "github_auth", "mcp__x__y",
        "ext__google-flow__flow_status", "rea_exec", "rea_info", "craft_exec", "craft_info")

    @Test fun smallTalkHasNoTools() {
        listOf("kaise ho", "Kaise ho bhai?", "hi", "Hello!", "thanks", "good morning", "kya haal hai", "how are you").forEach {
            assertTrue(it, ToolGate.isSmallTalk(it))
        }
        listOf(
            "ok", "yes do it", "fix the build", "kaise ho, ye bug fix karo", "hi\nopen main.kt", "explain /src",
            // Devanagari and mixed Hinglish must never be treated as small talk.
            "bhai इसे ठीक करो", "इसे ठीक करो", "वेबसाइट खोलो", "नमस्ते भाई", "hi ये बग ठीक करो", "कैसे हो?",
            "bhai file read karo", "mera app crash ho raha hai",
        ).forEach {
            assertFalse(it, ToolGate.isSmallTalk(it))
        }
    }

    @Test fun browserOnlyWhenAsked() {
        val plain = ToolGate.select(all, "fix the crash in ChatScreen.kt", emptySet(), false)
        assertFalse("browser" in plain); assertFalse("browser_read" in plain); assertFalse("vps" in plain)
        assertFalse("generate_image" in plain); assertTrue("read_file" in plain); assertTrue("web_search" in plain); assertTrue("mcp__x__y" in plain)
        listOf(
            "open youtube.com", "browser me google kholo", "go to https://example.com and log in", "website pe form bhar do",
            "वेबसाइट खोलो", "ब्राउज़र में गूगल खोलो", "यूट्यूब खोलो", "इंस्टाग्राम पे लॉग इन करो", "फ्लिपकार्ट पर देखो",
        ).forEach {
            assertTrue(it, "browser" in ToolGate.select(all, it, emptySet(), false))
        }
        assertFalse("फ़ाइल खोलो", "browser" in ToolGate.select(all, "फ़ाइल खोलो", emptySet(), false))
        // Follow-ups keep the browser once it was used, and the setting turns it on everywhere.
        assertTrue("browser" in ToolGate.select(all, "now click the second link", setOf("browser"), false))
        assertTrue("browser" in ToolGate.select(all, "kaise ho", emptySet(), true))
    }

    @Test fun otherHeavyToolsOnRequest() {
        assertTrue("vps" in ToolGate.select(all, "deploy this to my vps", emptySet(), false))
        assertTrue("vps" in ToolGate.select(all, "सर्वर पर डिप्लॉय करो", emptySet(), false))
        assertTrue("instabox_exec" in ToolGate.select(all, "run it on instabox", emptySet(), false))
        assertTrue("instabox_exec" in ToolGate.select(all, "इंस्टाबॉक्स पर बिल्ड करो", emptySet(), false))
        assertTrue("generate_image" in ToolGate.select(all, "make a logo for the app", emptySet(), false))
        assertTrue("generate_image" in ToolGate.select(all, "एक अच्छी तस्वीर बनाओ", emptySet(), false))
        assertTrue("generate_image" in ToolGate.select(all, "logo banao tasvir", emptySet(), false))
        assertTrue("github_auth" in ToolGate.select(all, "push this to github", emptySet(), false))
        assertTrue("github_auth" in ToolGate.select(all, "गिटहब रिपो चेक करो", emptySet(), false))
        assertTrue(ToolGate.wantsPhone("फोन में नोटिफिकेशन भेजो"))
        assertTrue(ToolGate.wantsPhone("एपीके इंस्टॉल करो"))
        assertFalse(ToolGate.wantsPhone("इसे ठीक करो"))
    }

    @Test fun extensionToolsRideWithTheBrowser() {
        assertFalse("ext__google-flow__flow_status" in ToolGate.select(all, "fix the crash in ChatScreen.kt", emptySet(), false))
        assertTrue("ext__google-flow__flow_status" in ToolGate.select(all, "open flow.google.com in the browser", emptySet(), false))
        assertTrue("ext__google-flow__flow_status" in ToolGate.select(all, "aur karo", setOf("ext__google-flow__flow_status"), false))
    }

    @Test fun reverseEngineeringOnlyWhenAsked() {
        val plain = ToolGate.select(all, "fix the crash in ChatScreen.kt", emptySet(), false)
        ToolGate.REVERSE_ENG.forEach { assertFalse(it, it in plain) }
        listOf("decompile this apk", "reverse engineer this binary", "inspect with jadx", "use ghidra on the library",
            "run rea on my app", "craft anything study this website", "use frida on my own app").forEach {
            val picked = ToolGate.select(all, it, emptySet(), false)
            ToolGate.REVERSE_ENG.forEach { n -> assertTrue("$it -> $n", n in picked) }
        }
        // Follow-up turns keep the tools once the agent used them; other heavy tools stay off.
        val follow = ToolGate.select(all, "keep going", setOf("rea_exec"), false)
        assertTrue("rea_info" in follow); assertTrue("craft_exec" in follow); assertFalse("browser" in follow); assertFalse("vps" in follow)
    }

    @Test fun craftMutationCommandsAreBlocked() {
        assertEquals("rebuild", craftBlockedCommand("rebuild ./project"))
        assertEquals("setup", craftBlockedCommand("--deep setup"))
        assertEquals("mcp", craftBlockedCommand("mcp serve"))
        assertEquals("project_change", craftBlockedCommand("project_change --set name=x"))
        assertNull(craftBlockedCommand("study --target app.apk"))
        assertNull(craftBlockedCommand("--help"))
        assertNull(craftBlockedCommand("analyze /root/work/setup"))
    }

    @Test fun setupMarkersParseProgressAndFailure() {
        val p = SetupMarkers.parse("@@STEP 3/9 Installing Node.js 22+\n@@WARN optional helper failed\nsome log line\n")
        assertEquals(3, p.step); assertEquals(9, p.total); assertEquals("Installing Node.js 22+", p.label)
        assertEquals(listOf("optional helper failed"), p.warnings)
        assertNull(p.failure); assertFalse(p.done)
        val f = SetupMarkers.parse("@@STEP 2/5 Base\n@@FAIL apt-get update failed. Retry.\n")
        assertEquals("apt-get update failed. Retry.", f.failure)
        assertTrue(SetupMarkers.parse("@@STEP 9/9 Done\n@@DONE\n").done)
    }

    @Test fun streamingMarkdownSplitsOnlyOutsideCode() {
        assertEquals(0, stableCut("hello"))
        val t = "para one\n\npara two"
        assertEquals(8, stableCut(t))
        val code = "intro\n\n```\nline\n\nmore\n"
        assertEquals(5, stableCut(code))
    }
}
