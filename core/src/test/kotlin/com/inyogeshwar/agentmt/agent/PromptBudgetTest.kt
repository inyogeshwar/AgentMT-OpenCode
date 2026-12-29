package com.inyogeshwar.agentmt.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** MCP tools are only offered for the servers a turn needs, so a connected server does not fill every request. */
class PromptBudgetTest {
    private val names = listOf("read_file", "web_search",
        "mcp__openai__price", "mcp__openai__models", "mcp__shadcn__list_components", "mcp__my_erp__invoice")

    @Test fun unrelatedServersAreDropped() {
        val keep = PromptBudget.mcpServersToKeep(names, "fix the crash in ChatScreen.kt", emptySet())
        assertTrue(keep.isEmpty())
        val kept = PromptBudget.filterMcpTools(names, keep)
        assertEquals(listOf("read_file", "web_search"), kept)
    }

    @Test fun mentionedServerStays() {
        val keep = PromptBudget.mcpServersToKeep(names, "openai se price nikaal ke dikhao", emptySet())
        assertEquals(setOf("openai"), keep)
        assertEquals(listOf("mcp__openai__price", "mcp__openai__models"), PromptBudget.filterMcpTools(names, keep).filter { it.startsWith("mcp__") })
    }

    @Test fun usedServerStaysForFollowUps() {
        val keep = PromptBudget.mcpServersToKeep(names, "aur ek component add karo", setOf("mcp__shadcn__list_components"))
        assertEquals(setOf("shadcn"), keep)
    }

    @Test fun askingAboutMcpKeepsEverything() {
        assertEquals(setOf("openai", "shadcn", "my_erp"), PromptBudget.mcpServersToKeep(names, "which mcp servers do I have?", emptySet()))
        assertEquals(setOf("openai", "shadcn", "my_erp"), PromptBudget.mcpServersToKeep(names, "sab server ke tools batao", emptySet()))
    }

    @Test fun noMcpToolsMeansNothingToFilter() {
        assertEquals(emptySet<String>(), PromptBudget.mcpServersToKeep(listOf("read_file"), "hi", emptySet()))
        assertEquals(listOf("read_file"), PromptBudget.filterMcpTools(listOf("read_file"), emptySet()))
    }

    @Test fun skillNoteListsInstalledSkillsShortly() {
        assertEquals("", PromptBudget.skillNote(emptyList()))
        val sk = (1..45).map { com.inyogeshwar.agentmt.agent.skills.Skill("s$it", "d".repeat(300), "user", "/x") }
        val note = PromptBudget.skillNote(sk)
        assertTrue(note.contains("- s1: "))
        assertTrue(note.contains("(+5 more"))
        assertTrue(note.lines().none { it.length > 140 })
    }
}
