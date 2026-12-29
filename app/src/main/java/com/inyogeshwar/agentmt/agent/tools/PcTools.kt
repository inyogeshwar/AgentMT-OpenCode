package com.inyogeshwar.agentmt.agent.tools

import com.inyogeshwar.agentmt.core.pc.PcHub
import com.inyogeshwar.agentmt.core.pc.PcLink
import org.json.JSONObject

private fun noPc() = ToolResult("No PC is connected. The user can pair one in Settings → Connect to PC (run `node agentmt-pc.mjs` on the PC).", true)

private suspend fun withPc(block: suspend (PcLink, PcLink.Pc) -> ToolResult): ToolResult {
    val link = PcHub.link ?: return noPc()
    val pc = PcHub.active ?: return noPc()
    return try { block(link, pc) } catch (e: Exception) { ToolResult("PC ${pc.name} (${pc.address}): ${e.message ?: e.javaClass.simpleName}", true) }
}

/** Reads a text file on the connected PC (max 5 MB on the companion side, 60 KB returned). */
class PcReadFileTool : Tool {
    override val name = "pc_read_file"
    override val kind = ToolKind.Read
    override val description = "Read a file on the user's connected PC. Relative paths start at the companion's root (or the PC user's home). Returns text (first 60 KB)."
    override val schema = schema(p("path", "string", "Path on the PC"), required = listOf("path"))
    override fun target(args: JSONObject) = "pc:" + args.optString("path")
    override fun environment(args: JSONObject) = "pc"
    override fun summary(args: JSONObject) = "Read ${args.optString("path")} on PC"
    override suspend fun run(args: JSONObject, ctx: ToolContext) = withPc { link, pc ->
        val bytes = link.read(pc, args.optString("path"))
        if (bytes.take(8000).any { it == 0.toByte() }) ToolResult("Binary file (${bytes.size} bytes); use run_command environment pc to inspect it.", true)
        else {
            val text = bytes.toString(Charsets.UTF_8)
            ToolResult(text.take(60_000) + if (text.length > 60_000) "\n… truncated (${text.length} chars)" else "")
        }
    }
}

/** Writes a text file on the connected PC (creates parent folders). Same approval as local file writes. */
class PcWriteFileTool : Tool {
    override val name = "pc_write_file"
    override val kind = ToolKind.Write
    override val description = "Create or overwrite a text file on the user's connected PC (parent folders are created)."
    override val schema = schema(p("path", "string", "Path on the PC"), p("content", "string", "Full file content"), required = listOf("path", "content"))
    override fun target(args: JSONObject) = "pc:" + args.optString("path")
    override fun environment(args: JSONObject) = "pc"
    override fun summary(args: JSONObject) = "Wrote ${args.optString("path")} on PC"
    override fun preview(args: JSONObject, ctx: ToolContext) = "[${PcHub.active?.name ?: "PC"}] ${args.optString("path")}\n\n" + args.optString("content").take(4000)
    override suspend fun run(args: JSONObject, ctx: ToolContext) = withPc { link, pc ->
        val r = link.write(pc, args.optString("path"), args.optString("content").toByteArray(Charsets.UTF_8))
        ToolResult("Wrote ${r.optLong("size")} bytes to ${r.optString("path")} on ${pc.name}.")
    }
}

/** Lists a folder on the connected PC. */
class PcListDirTool : Tool {
    override val name = "pc_list_dir"
    override val kind = ToolKind.Read
    override val description = "List a folder on the user's connected PC (name, type, size). Empty path = the companion's root/home."
    override val schema = schema(p("path", "string", "Folder on the PC; default the root/home"))
    override fun target(args: JSONObject) = "pc:" + args.optString("path").ifBlank { "." }
    override fun environment(args: JSONObject) = "pc"
    override fun summary(args: JSONObject) = "Listed ${args.optString("path").ifBlank { "home" }} on PC"
    override suspend fun run(args: JSONObject, ctx: ToolContext) = withPc { link, pc ->
        val o = link.list(pc, args.optString("path"))
        val a = o.optJSONArray("entries")
        val lines = (0 until (a?.length() ?: 0)).take(500).map { i -> a!!.getJSONObject(i).let { e ->
            e.optString("name") + when (e.optString("type")) { "dir" -> "/"; "link" -> " @"; else -> "  (${e.optLong("size")} B)" }
        } }
        ToolResult("${o.optString("path")} on ${pc.name}:\n" + lines.joinToString("\n").ifEmpty { "(empty)" } +
            if ((a?.length() ?: 0) > 500) "\n… ${a!!.length() - 500} more" else "")
    }
}
