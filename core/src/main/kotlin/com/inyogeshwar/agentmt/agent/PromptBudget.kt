package com.inyogeshwar.agentmt.agent

/**
 * Keeps the per-turn request small: every MCP tool of every connected server was offered on each step even when the
 * turn had nothing to do with that server. Pure Kotlin (no Android types) so the desktop build can share it.
 */
object PromptBudget {
    /** MCP tool names are mcp__<server>__<tool>; the server slug is the middle part. */
    private const val MCP_PREFIX = "mcp__"

    /**
     * The MCP server slugs a turn really needs: every server when the user asks about MCP or "all servers",
     * otherwise only the servers whose tools the agent already used in this conversation, or whose name the user
     * mentions ("openai se price lao" keeps the openai server).
     */
    fun mcpServersToKeep(names: List<String>, recentUserText: String, usedTools: Set<String>): Set<String> {
        val slugs = LinkedHashMap<String, String>()
        names.filter { it.startsWith(MCP_PREFIX) }.forEach { n ->
            val slug = n.removePrefix(MCP_PREFIX).substringBefore("__")
            slugs.putIfAbsent(slug, slug.replace('_', ' '))
        }
        if (slugs.isEmpty()) return emptySet()
        val text = recentUserText.lowercase()
        if (ALL_MCP.containsMatchIn(text)) return slugs.keys
        return slugs.filter { (slug, words) ->
            usedTools.any { it.startsWith("${MCP_PREFIX}${slug}__") } || words.split(' ').any { it.length > 2 && it in text }
        }.keys
    }

    /** MCP tools whose server is in [servers]; everything else is left alone. */
    fun filterMcpTools(names: List<String>, servers: Set<String>): List<String> =
        names.filter { n -> !n.startsWith(MCP_PREFIX) || n.removePrefix(MCP_PREFIX).substringBefore("__") in servers }

    /**
     * The skills the user installed (their own, plugins', the project's), one short line each and capped, so the
     * model knows what load_skill can load without the full descriptions filling the request. Empty when none exist.
     */
    fun skillNote(skills: List<com.inyogeshwar.agentmt.agent.skills.Skill>, max: Int = 40, descChars: Int = 120): String {
        if (skills.isEmpty()) return ""
        val shown = skills.take(max)
        return buildString {
            append("\n# Skills\nLoad one with load_skill when the task matches it.\n")
            shown.forEach { sk ->
                val d = sk.description.replace(Regex("\\s+"), " ").trim()
                append("- ").append(sk.name)
                if (d.isNotEmpty()) append(": ").append(if (d.length > descChars) d.take(descChars - 1) + "…" else d)
                append('\n')
            }
            if (skills.size > shown.size) append("(+").append(skills.size - shown.size).append(" more; ask load_skill by name)\n")
        }
    }

    private val ALL_MCP = Regex("\\bmcp\\b|sab server|all server|every server")
}
