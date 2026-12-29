package com.inyogeshwar.agentmt.agent

import com.inyogeshwar.agentmt.agent.tools.ToolKind
import com.inyogeshwar.agentmt.data.db.RuleEntity
import com.inyogeshwar.agentmt.data.prefs.ApprovalMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class PermissionAndInstructionsTest {

    @Test
    fun denyRuleCatchesCommandSubstitutionAndBackticks() {
        val rules = listOf(RuleEntity(id = 1L, tool = "run_command", pattern = "rm -rf *", action = "deny", sortOrder = 0, createdAt = 0L))
        assertEquals(
            Decision.Deny,
            PermissionEngine.decide("run_command", ToolKind.Execute, "echo \$(rm -rf /tmp/x)", ApprovalMode.AutoAll, rules).first,
        )
        assertEquals(
            Decision.Deny,
            PermissionEngine.decide("run_command", ToolKind.Execute, "echo \"\$(rm -rf /tmp/x)\"", ApprovalMode.AutoAll, rules).first,
        )
        assertEquals(
            Decision.Deny,
            PermissionEngine.decide("run_command", ToolKind.Execute, "echo `rm -rf /tmp/x`", ApprovalMode.AutoAll, rules).first,
        )
    }

    @Test
    fun exactAllowRuleMatchesApprovedChainedCommandOnly() {
        val approved = "git status && git diff"
        val rules = listOf(
            RuleEntity(id = 1L, tool = "run_command", pattern = PermissionEngine.exact(approved), action = "allow", sortOrder = 0, createdAt = 0L),
            RuleEntity(id = 2L, tool = "run_command", pattern = "git status*", action = "allow", sortOrder = 1, createdAt = 0L),
        )
        assertEquals(
            Decision.Allow,
            PermissionEngine.decide("run_command", ToolKind.Execute, approved, ApprovalMode.AskAll, rules).first,
        )
        assertEquals(
            Decision.Ask,
            PermissionEngine.decide("run_command", ToolKind.Execute, "git status && rm -rf /tmp/x", ApprovalMode.AskAll, rules).first,
        )
    }

    @Test
    fun agentsInstructionsWalksUpToGitRootAndLoadsAgentMtDir() {
        val repo = createTempDirectory("agentmt-instr").toFile()
        try {
            File(repo, ".git").mkdir()
            File(repo, "AGENTS.md").writeText("ROOT_RULE")
            val sub = File(repo, "packages/web").apply { mkdirs() }
            File(sub, "CLAUDE.md").writeText("WEB_FALLBACK_RULE")
            File(sub, ".agentmt").mkdirs()
            File(sub, ".agentmt/AGENTS.md").writeText("LOCAL_AGENTMT_RULE")

            val combined = SystemPrompt.agentsInstructions(sub)
            assertTrue(combined.contains("ROOT_RULE"))
            assertTrue(combined.contains("WEB_FALLBACK_RULE"))
            assertTrue(combined.contains("LOCAL_AGENTMT_RULE"))
            assertTrue(combined.indexOf("ROOT_RULE") < combined.indexOf("WEB_FALLBACK_RULE"))
            assertTrue(combined.indexOf("WEB_FALLBACK_RULE") < combined.indexOf("LOCAL_AGENTMT_RULE"))
        } finally {
            repo.deleteRecursively()
        }
    }
}
