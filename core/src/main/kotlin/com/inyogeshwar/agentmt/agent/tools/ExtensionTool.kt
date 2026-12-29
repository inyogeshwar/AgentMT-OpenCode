package com.inyogeshwar.agentmt.agent.tools

import org.json.JSONObject

/**
 * One tool an installed browser extension declared in its manifest (`mcp_tools`) and implements in its background
 * worker. Exposed to the model as `ext__<extension>__<tool>`; nothing exists until the user installs an extension.
 *
 * @param call runs the tool in the extension's worker, returning (text, error)
 */
class ExtensionTool(
    extensionSlug: String,
    private val extensionName: String,
    private val toolName: String,
    private val toolDescription: String,
    private val toolSchema: JSONObject,
    private val call: suspend (JSONObject) -> Pair<String?, String?>,
) : Tool {
    override val name = "ext__${extensionSlug}__$toolName".replace(Regex("[^A-Za-z0-9_-]"), "_").take(64)
    override val description = "[$extensionName extension] $toolDescription".take(1024)
    override val schema: JSONObject = toolSchema
    override val kind = ToolKind.Network
    override fun target(args: JSONObject) = "$extensionName/$toolName"
    override fun summary(args: JSONObject) = "Called $toolName on the $extensionName extension"
    override fun preview(args: JSONObject, ctx: ToolContext) = args.toString(2).take(2000)

    override suspend fun run(args: JSONObject, ctx: ToolContext): ToolResult {
        val (text, err) = call(args)
        return if (err != null) ToolResult(err, isError = true) else ToolResult(text.orEmpty().take(60_000))
    }
}
