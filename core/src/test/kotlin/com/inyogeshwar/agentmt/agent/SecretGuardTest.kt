package com.inyogeshwar.agentmt.agent

import com.inyogeshwar.agentmt.agent.secrets.SecretGuard
import com.inyogeshwar.agentmt.data.secure.SecretStore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretGuardTest {
    class MemStore : SecretStore {
        val m = LinkedHashMap<String, String>()
        override fun put(name: String, value: String) { m[name] = value }
        override fun get(name: String) = m[name]
        override fun has(name: String) = name in m
        override fun names() = m.keys.toSet()
        override fun remove(name: String) { m.remove(name) }
    }

    private val or = "sk-or-v1-" + "a1B2c3D4e5F6g7H8i9J0".repeat(3)
    private val oa = "sk-proj-" + "Zx9Yw8Vu7Ts6Rq5Po4Nm3Lk2".repeat(2)
    private val ant = "sk-ant-api03-" + "Qw3Er4Ty5Ui6Op7As8Df9".repeat(2)
    private val goog = "AIza" + "SyD3x9F2k4L5m6N7o8P9q0R1s2T3u4V5w6X"
    private val gh = "ghp_" + "A1b2C3d4E5f6G7h8I9j0K1l2M3n4O5p6Q7r8"
    private val pat = "github_pat_" + "11ABCDEFG0123456789_abcdefghijklmnopqrstuvwxyzABCDEF"
    private val aws = "AKIAIOSFODNN7EXAMPLE"
    private val slack = "xoxb-123456789012-abcdefghijkl"

    @Test fun detectsKnownShapes() {
        val text = "or $or openai $oa ant $ant google $goog gh $gh pat $pat aws $aws slack $slack"
        val kinds = SecretGuard.detect(text).map { it.kind.id }
        assertEquals(listOf("openrouter_key", "openai_key", "anthropic_key", "google_key", "github_token", "github_token", "aws_key", "slack_token"), kinds)
    }

    @Test fun genericHighEntropyButNotHashesOrWords() {
        assertTrue(SecretGuard.detect("token: Hq8vT2nLx4Rk9Pz7Wm3Yc6Bf1Gd5Js0A").isNotEmpty())
        assertTrue(SecretGuard.detect("commit 27d6887a1b2c3d4e5f60718293a4b5c6d7e8f901 done").isEmpty())
        assertTrue(SecretGuard.detect("see app/src/main/java/com/inyogeshwar/agentmt/feature/chat/ChatScreen.kt").isEmpty())
        assertTrue(SecretGuard.detect("ThisIsJustAVeryLongCamelCaseIdentifierName").isEmpty())
    }

    @Test fun protectStoresAndReplacesWithPlaceholder() {
        val st = MemStore()
        val p = SecretGuard.protect("use $or please, again $or", st)
        assertEquals("use {{secret:openrouter_key}} please, again {{secret:openrouter_key}}", p.text)
        assertEquals(or, st.get(SecretGuard.PREFIX + "openrouter_key"))
        assertFalse(p.text.contains(or))
        // Same value later reuses the name; a different one gets a suffix.
        assertEquals("{{secret:openrouter_key}}", SecretGuard.protect(or, st).text)
        val other = "sk-or-v1-" + "Z9y8X7w6V5u4T3s2R1q0".repeat(3)
        assertEquals("{{secret:openrouter_key_2}}", SecretGuard.protect(other, st).text)
    }

    @Test fun toolsResolveLocallyAndOutputIsMasked() {
        val st = MemStore()
        val p = SecretGuard.protect("key $gh", st)
        val args = JSONObject().put("command", "curl -H 'Authorization: token {{secret:github_token}}' x").put("env", JSONObject().put("T", "{{secret:github_token}}"))
        val r = SecretGuard.resolveArgs(args, st)
        assertTrue(r.getString("command").contains(gh)); assertEquals(gh, r.getJSONObject("env").getString("T"))
        assertTrue(args.getString("command").contains("{{secret:github_token}}")) // original untouched
        assertEquals("echo {{secret:github_token}}", SecretGuard.mask("echo $gh", st))
        assertEquals(1, p.saved.size)
    }

    @Test fun maskRedactsProviderKeysAndFreshPatterns() {
        val st = MemStore(); st.put("provider.openai", oa)
        val out = SecretGuard.mask("got $oa and $aws", st)!!
        assertFalse(out.contains(oa)); assertFalse(out.contains(aws))
    }

    @Test fun undoRestoresAndRemovesOnlyNewEntries() {
        val st = MemStore()
        val first = SecretGuard.protect(slack, st)
        val again = SecretGuard.protect("x $slack y $aws", st)
        val raw = SecretGuard.undo(again.text, again.saved, st)
        assertEquals("x $slack y $aws", raw)
        assertTrue(st.has(SecretGuard.PREFIX + first.saved[0].name)) // existing one stays
        assertFalse(st.has(SecretGuard.PREFIX + "aws_key"))
    }
}
