package com.inyogeshwar.agentmt

import com.inyogeshwar.agentmt.agent.AgentEngine
import com.inyogeshwar.agentmt.agent.Decision
import com.inyogeshwar.agentmt.agent.PermissionEngine
import com.inyogeshwar.agentmt.agent.llm.parseOpenAiModels
import com.inyogeshwar.agentmt.agent.plugins.CommandStore
import com.inyogeshwar.agentmt.agent.plugins.SlashCommand
import com.inyogeshwar.agentmt.agent.skills.RepoRef
import com.inyogeshwar.agentmt.agent.tools.ToolKind
import com.inyogeshwar.agentmt.agent.tools.countOccurrences
import com.inyogeshwar.agentmt.agent.tools.globToRegex
import com.inyogeshwar.agentmt.agent.tools.unifiedDiff
import com.inyogeshwar.agentmt.data.backup.BackupCrypto
import com.inyogeshwar.agentmt.data.db.MessageEntity
import com.inyogeshwar.agentmt.data.db.RuleEntity
import com.inyogeshwar.agentmt.data.prefs.ApprovalMode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreLogicTest {
    @Test fun glob() {
        assertTrue(globToRegex("**/*.kt").matches("app/src/Main.kt"))
        assertTrue(globToRegex("**/*.kt").matches("Main.kt"))
        assertFalse(globToRegex("src/*.kt").matches("src/a/B.kt"))
        assertTrue(globToRegex("src/{a,b}.ts").matches("src/b.ts"))
    }

    @Test fun diffAndCount() {
        val d = unifiedDiff("a\nb\nc", "a\nB\nc")
        assertTrue(d.contains("- b")); assertTrue(d.contains("+ B"))
        assertEquals(2, countOccurrences("foo bar foo", "foo"))
        assertEquals(0, countOccurrences("abc", ""))
    }

    @Test fun permissions() {
        val rules = listOf(RuleEntity(1, "run_command", "ls *", "allow", 0, 0), RuleEntity(2, "*", "secrets/**", "deny", 1, 0))
        assertEquals(Decision.Allow, PermissionEngine.decide("run_command", ToolKind.Execute, "ls -la", ApprovalMode.AskWrites, rules).first)
        assertEquals(Decision.Ask, PermissionEngine.decide("run_command", ToolKind.Execute, "rm -rf x", ApprovalMode.AskWrites, rules).first)
        assertEquals(Decision.Deny, PermissionEngine.decide("read_file", ToolKind.Read, "secrets/key.txt", ApprovalMode.AskWrites, rules).first)
        assertEquals(Decision.Allow, PermissionEngine.decide("read_file", ToolKind.Read, "a.txt", ApprovalMode.AskWrites, rules).first)
        assertEquals(Decision.Allow, PermissionEngine.decide("edit_file", ToolKind.Write, "a.txt", ApprovalMode.AutoEdits, emptyList()).first)
    }

    @Test fun permissionShellSafetyExactAndEnv() {
        val gitAllow = listOf(
            RuleEntity(1, "run_command", "git *", "allow", 0, 0, env = "linux"),
            RuleEntity(2, "run_command", "rm *", "deny", 1, 0, env = "any"),
        )
        // Simple command allowed on linux.
        assertEquals(Decision.Allow, PermissionEngine.decide("run_command", ToolKind.Execute, "git status", ApprovalMode.AskWrites, gitAllow, "linux").first)
        // Chained commands, substitution and redirects must never be auto-allowed.
        assertFalse(PermissionEngine.matches("git *", "git status; echo hi", ToolKind.Execute))
        assertEquals(Decision.Ask, PermissionEngine.decide("run_command", ToolKind.Execute, "git status; echo hi", ApprovalMode.AskWrites, gitAllow, "linux").first)
        assertEquals(Decision.Ask, PermissionEngine.decide("run_command", ToolKind.Execute, "git status && whoami", ApprovalMode.AskWrites, gitAllow, "linux").first)
        assertEquals(Decision.Ask, PermissionEngine.decide("run_command", ToolKind.Execute, "git log | cat", ApprovalMode.AskWrites, gitAllow, "linux").first)
        assertEquals(Decision.Ask, PermissionEngine.decide("run_command", ToolKind.Execute, "git diff $(id)", ApprovalMode.AskWrites, gitAllow, "linux").first)
        assertEquals(Decision.Ask, PermissionEngine.decide("run_command", ToolKind.Execute, "git commit -m `id`", ApprovalMode.AskWrites, gitAllow, "linux").first)
        assertEquals(Decision.Ask, PermissionEngine.decide("run_command", ToolKind.Execute, "git status > out.txt", ApprovalMode.AskWrites, gitAllow, "linux").first)
        // Deny rule catches dangerous part inside chained command.
        assertEquals(Decision.Deny, PermissionEngine.decide("run_command", ToolKind.Execute, "git status; rm -rf x", ApprovalMode.AskWrites, gitAllow, "linux").first)
        assertEquals(Decision.Deny, PermissionEngine.decide("run_command", ToolKind.Execute, "echo ok && rm -rf x", ApprovalMode.AutoAll, gitAllow, "phone").first)
        // Single-quoted punctuation is literal and stays safe.
        assertEquals(Decision.Allow, PermissionEngine.decide("run_command", ToolKind.Execute, "git commit -m 'a; b && c'", ApprovalMode.AskWrites, gitAllow, "linux").first)
        // Double-quoted command substitution is still unsafe.
        assertEquals(Decision.Ask, PermissionEngine.decide("run_command", ToolKind.Execute, "git commit -m \"$(id)\"", ApprovalMode.AskWrites, gitAllow, "linux").first)

        // Exact rules saved by "Always allow" do not treat '*' as a wildcard.
        val exactRules = listOf(RuleEntity(1, "run_command", PermissionEngine.exact("echo a*b"), "allow", 0, 0, env = "phone"))
        assertEquals(Decision.Allow, PermissionEngine.decide("run_command", ToolKind.Execute, "echo a*b", ApprovalMode.AskWrites, exactRules, "phone").first)
        assertEquals(Decision.Ask, PermissionEngine.decide("run_command", ToolKind.Execute, "echo axxxb", ApprovalMode.AskWrites, exactRules, "phone").first)

        // Environment isolation: phone/linux/legacy allow rules never silently apply to pc, while deny rules do.
        assertEquals(Decision.Ask, PermissionEngine.decide("run_command", ToolKind.Execute, "git status", ApprovalMode.AskWrites, gitAllow, "phone").first)
        assertEquals(Decision.Ask, PermissionEngine.decide("run_command", ToolKind.Execute, "git status", ApprovalMode.AskWrites, gitAllow, "pc").first)
        val legacyAllow = listOf(RuleEntity(1, "run_command", "ls *", "allow", 0, 0, env = ""))
        assertEquals(Decision.Allow, PermissionEngine.decide("run_command", ToolKind.Execute, "ls -la", ApprovalMode.AskWrites, legacyAllow, "phone").first)
        assertEquals(Decision.Ask, PermissionEngine.decide("run_command", ToolKind.Execute, "ls -la", ApprovalMode.AskWrites, legacyAllow, "pc").first)
        val legacyDeny = listOf(RuleEntity(1, "run_command", "rm *", "deny", 0, 0, env = ""))
        assertEquals(Decision.Deny, PermissionEngine.decide("run_command", ToolKind.Execute, "rm -rf /", ApprovalMode.AutoAll, legacyDeny, "pc").first)
    }

    @Test fun migrateLegacyTokensUnifiesGitHubAndStitch() {
        val data = LinkedHashMap<String, String>()
        val store = object : com.inyogeshwar.agentmt.data.secure.SecretStore {
            override fun put(name: String, value: String) { data[name] = value }
            override fun get(name: String) = data[name]
            override fun has(name: String) = data.containsKey(name)
            override fun names() = data.keys.toSet()
            override fun remove(name: String) { data.remove(name) }
        }
        store.put("mcp:github", "ghp_old")
        store.put("stitch", "st_old")
        com.inyogeshwar.agentmt.app.migrateLegacyTokens(store)
        assertEquals("ghp_old", store.get("github"))
        assertFalse(store.has("mcp:github"))
        assertFalse(store.has("stitch"))
        assertTrue(store.get("mcp:stitch:headers")!!.contains("st_old"))
        // Existing canonical "github" token must not be overwritten.
        store.put("github", "ghp_new")
        store.put("mcp:github", "ghp_stale")
        com.inyogeshwar.agentmt.app.migrateLegacyTokens(store)
        assertEquals("ghp_new", store.get("github"))
        assertFalse(store.has("mcp:github"))
    }

    @Test fun toolDiffCountsComputesRealLineCounts() {
        assertEquals(2 to 1, com.inyogeshwar.agentmt.feature.chat.toolDiffCounts("edit_file", """{"old_text":"a","new_text":"x\ny"}""", null))
        assertEquals(3 to 0, com.inyogeshwar.agentmt.feature.chat.toolDiffCounts("write_file", """{"content":"1\n2\n3"}""", null))
        assertEquals(2 to 1, com.inyogeshwar.agentmt.feature.chat.toolDiffCounts("patch", """{"patch":"--- a\n+++ b\n-old\n+new1\n+new2"}""", null))
        assertEquals(null, com.inyogeshwar.agentmt.feature.chat.toolDiffCounts("read_file", """{"path":"a.kt"}""", "abc"))
    }

    @Test fun gitStatusParserAndShellQuote() {
        val parsed = com.inyogeshwar.agentmt.feature.git.parseGitStatusPorcelain(" M app/Main.kt\nA  new.kt\n?? tmp.txt\nR  old.kt -> renamed.kt\n")
        assertEquals(4, parsed.size)
        assertEquals("app/Main.kt", parsed[0].path); assertFalse(parsed[0].staged); assertFalse(parsed[0].untracked)
        assertEquals("new.kt", parsed[1].path); assertTrue(parsed[1].staged)
        assertEquals("tmp.txt", parsed[2].path); assertTrue(parsed[2].untracked)
        assertEquals("renamed.kt", parsed[3].path); assertTrue(parsed[3].staged)
        assertEquals("'it'\\''s ok'", com.inyogeshwar.agentmt.feature.git.shellQuote("it's ok"))
    }

    @Test fun planFileRewindUsesEarliestBackupPerFile() {
        val cp1 = com.inyogeshwar.agentmt.agent.EditCheckpoint(
            "t1", 1,
            listOf(com.inyogeshwar.agentmt.agent.FileBackup("/p/a.kt", true, "v1".toByteArray())),
            messageId = 10L,
        )
        val cp2 = com.inyogeshwar.agentmt.agent.EditCheckpoint(
            "t2", 2,
            listOf(
                com.inyogeshwar.agentmt.agent.FileBackup("/p/a.kt", true, "v2".toByteArray()),
                com.inyogeshwar.agentmt.agent.FileBackup("/p/new.kt", false, null),
            ),
            messageId = 20L,
        )
        val cpEarlier = com.inyogeshwar.agentmt.agent.EditCheckpoint(
            "t0", 0,
            listOf(com.inyogeshwar.agentmt.agent.FileBackup("/p/keep.kt", true, "orig".toByteArray())),
            messageId = 5L,
        )
        val plan = com.inyogeshwar.agentmt.agent.planFileRewind(listOf(cpEarlier, cp1, cp2), 10L)
        assertEquals(2, plan.size)
        assertEquals("v1", String(plan["/p/a.kt"]!!.bytes!!))
        assertFalse(plan["/p/new.kt"]!!.existed)
        assertFalse(plan.containsKey("/p/keep.kt"))
    }

    @Test fun historyDropsUnansweredToolCallsAndKeepsAttachmentsText() {
        val rows = listOf(
            MessageEntity(1, "s", "user", "hi", createdAt = 0, attachmentsJson = "[]"),
            MessageEntity(2, "s", "assistant", "", toolCallsJson = """[{"id":"t1","name":"read_file","arguments":"{}"},{"id":"t2","name":"glob","arguments":"{}"}]""", createdAt = 0),
            MessageEntity(3, "s", "tool", "content", toolCallId = "t1", toolName = "read_file", status = "ok", createdAt = 0),
        )
        val h = AgentEngine.buildHistory(rows) { _, _ -> "\n<attached_file>x</attached_file>" to emptyList() }
        assertEquals(3, h.size)
        assertTrue(h[0].text.contains("attached_file"))
        assertEquals(listOf("t1"), h[1].toolCalls.map { it.id })
    }

    @Test fun openRouterCatalogCapabilities() {
        val body = """{"data":[{"id":"a/vision","architecture":{"input_modalities":["text","image"]},"supported_parameters":["tools"],"context_length":128000},{"id":"b/text"}]}"""
        val m = parseOpenAiModels(body)
        assertEquals(true, m.first { it.id == "a/vision" }.vision)
        assertEquals(true, m.first { it.id == "a/vision" }.tools)
        assertEquals(null, m.first { it.id == "b/text" }.vision)
    }

    @Test fun repoRefs() {
        assertEquals(RepoRef("anthropics", "skills", "skills/pdf", "main"), RepoRef.parse("https://github.com/anthropics/skills/tree/main/skills/pdf"))
        assertEquals(RepoRef("o", "r", "x/y"), RepoRef.parse("https://skills.sh/o/r/x/y"))
        assertEquals(RepoRef("o", "r"), RepoRef.parse("o/r"))
        assertEquals(null, RepoRef.parse("nope"))
    }

    @Test fun slashExpansion() {
        val c = SlashCommand("x", "", "Fix \$ARGUMENTS in \$1", "t")
        assertEquals("Fix login bug in login", CommandStore.expand(c, "login bug"))
    }

    @Test fun backupCryptoRoundTripAndWrongPass() {
        val blob = BackupCrypto.encrypt("secret".toByteArray(), "correct horse")
        assertArrayEquals("secret".toByteArray(), BackupCrypto.decrypt(blob, "correct horse"))
        try { BackupCrypto.decrypt(blob, "wrong"); throw AssertionError("expected") } catch (e: BackupCrypto.WrongPassphrase) { }
    }
}
