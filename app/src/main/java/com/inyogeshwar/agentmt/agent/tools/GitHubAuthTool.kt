package com.inyogeshwar.agentmt.agent.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Configures the GitHub CLI inside Linux from the PAT saved in Settings. */
class GitHubAuthTool(private val setup: suspend () -> String) : Tool {
    override val name = "github_auth"
    override val kind = ToolKind.Execute
    override val description = "Configure the GitHub CLI (gh) inside Linux using the personal access token saved in Settings. " +
        "Call this once before using gh commands. To save or change the token, the user opens Settings → GitHub token."
    override val schema = schema(p("force", "boolean", "Rewrite the gh config even if it already exists"), required = emptyList())
    override fun target(args: JSONObject) = "github.com"
    override fun summary(args: JSONObject) = "Configuring GitHub CLI"

    override suspend fun run(args: JSONObject, ctx: ToolContext): ToolResult = withContext(Dispatchers.IO) {
        val out = runCatching { setup() }.getOrElse { "GitHub setup failed: ${it.message ?: it.javaClass.simpleName}" }
        ToolResult(
            out,
            isError = out.startsWith("GitHub setup failed") ||
                out.startsWith("GitHub rejected") ||
                out.startsWith("Could not write") ||
                out.startsWith("No GitHub") ||
                out.startsWith("Install Linux"),
        )
    }
}
