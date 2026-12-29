package com.inyogeshwar.agentmt.agent.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Runs a separate background agent session and returns its final answer. */
class SubagentTool(private val run: suspend (String) -> String) : Tool {
    override val name = "spawn_subagent"
    override val kind = ToolKind.Execute
    override val description = "Delegate a focused task to a separate agent session. Use for research, review or a self-contained change " +
        "that can run in parallel with your own work. Returns the subagent's final answer; verify its file changes yourself."
    override val schema = schema(p("task", "string", "A complete, self-contained instruction for the subagent"), required = listOf("task"))
    override fun target(args: JSONObject) = args.optString("task")
    override fun summary(args: JSONObject) = "Subagent: ${target(args).take(70)}"
    override suspend fun run(args: JSONObject, ctx: ToolContext): ToolResult = withContext(Dispatchers.IO) {
        val task = args.optString("task").trim()
        if (task.isEmpty()) return@withContext ToolResult("task is required", true)
        val out = runCatching { run(task) }.getOrElse { "Subagent failed: ${it.message ?: it.javaClass.simpleName}" }
        ToolResult(out, isError = out.startsWith("Subagent failed"))
    }
}
