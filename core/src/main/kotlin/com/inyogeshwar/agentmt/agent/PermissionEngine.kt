package com.inyogeshwar.agentmt.agent

import com.inyogeshwar.agentmt.agent.tools.ToolKind
import com.inyogeshwar.agentmt.agent.tools.globToRegex
import com.inyogeshwar.agentmt.data.db.RuleEntity
import com.inyogeshwar.agentmt.data.prefs.ApprovalMode

enum class Decision { Allow, Ask, Deny }

object PermissionEngine {
    /** Prefix saved by "Always allow" so literal '*' or '?' characters never act as wildcards. */
    const val EXACT_PREFIX = "exact:"

    fun exact(target: String): String = EXACT_PREFIX + target
    fun isExact(pattern: String): Boolean = pattern.startsWith(EXACT_PREFIX)
    fun displayPattern(pattern: String): String = if (isExact(pattern)) pattern.removePrefix(EXACT_PREFIX) else pattern

    /** First matching rule wins; otherwise the approval mode decides by tool kind. */
    fun decide(
        tool: String,
        kind: ToolKind,
        target: String,
        mode: ApprovalMode,
        rules: List<RuleEntity>,
        env: String = "",
    ): Pair<Decision, RuleEntity?> {
        val unsafe = kind == ToolKind.Execute && hasUnsafeShellConstruct(target)
        val parts = if (unsafe) splitCommandParts(target) else emptyList()
        for (r in rules) {
            if (r.tool != "*" && !r.tool.equals(tool, true)) continue
            val isDeny = r.action == "deny"
            if (!envMatches(r.env, env, isDeny)) continue
            when (r.action) {
                "deny" -> {
                    if (matchesPattern(r.pattern, target, kind) || (unsafe && parts.any { matchesPattern(r.pattern, it, kind) })) {
                        return Decision.Deny to r
                    }
                }
                "allow" -> {
                    // Allow rules never cover chained commands, command substitution or redirects.
                    // An exact rule is the very command the user approved, so chaining in it is fine.
                    if ((!unsafe || isExact(r.pattern)) && matchesPattern(r.pattern, target, kind)) return Decision.Allow to r
                }
                else -> {
                    if (matchesPattern(r.pattern, target, kind) || (unsafe && parts.any { matchesPattern(r.pattern, it, kind) })) {
                        return Decision.Ask to r
                    }
                }
            }
        }
        val d = when (mode) {
            ApprovalMode.AskAll -> Decision.Ask
            ApprovalMode.AskWrites -> if (kind == ToolKind.Read) Decision.Allow else Decision.Ask
            ApprovalMode.AutoAll -> Decision.Allow
            ApprovalMode.AutoEdits -> if (kind == ToolKind.Read || kind == ToolKind.Write) Decision.Allow else Decision.Ask
        }
        return d to null
    }

    /** Matches [pattern] against [target]; returns false for unsafe chained/substituted/redirected commands. */
    fun matches(pattern: String, target: String, kind: ToolKind): Boolean {
        if (kind == ToolKind.Execute && hasUnsafeShellConstruct(target)) return false
        return matchesPattern(pattern, target, kind)
    }

    private fun matchesPattern(pattern: String, target: String, kind: ToolKind): Boolean {
        if (isExact(pattern)) return pattern.removePrefix(EXACT_PREFIX) == target
        if (pattern.isBlank() || pattern == "*" || pattern == "**") return true
        return if (kind == ToolKind.Read || kind == ToolKind.Write) globToRegex(pattern).matches(target.removePrefix("./"))
        else Regex("^" + pattern.split("*").joinToString(".*") { Regex.escape(it) } + "$").matches(target)
    }

    private fun envMatches(ruleEnv: String, currentEnv: String, isDeny: Boolean): Boolean {
        val re = ruleEnv.trim().lowercase()
        val ce = currentEnv.trim().lowercase()
        if (re == "any") return true
        if (re.isEmpty()) return isDeny || ce != "pc"
        return re == ce
    }

    /** True when [cmd] contains unquoted chaining (; && || | & newline), redirects (< >), or substitution ($( ) / backticks). */
    fun hasUnsafeShellConstruct(cmd: String): Boolean {
        var inSingle = false
        var inDouble = false
        var escaped = false
        for (i in cmd.indices) {
            val ch = cmd[i]
            if (inSingle) {
                if (ch == '\'') inSingle = false
                continue
            }
            if (escaped) {
                escaped = false
                continue
            }
            if (ch == '\\') {
                escaped = true
                continue
            }
            if (inDouble) {
                when (ch) {
                    '"' -> inDouble = false
                    '`' -> return true
                    '$' -> if (i + 1 < cmd.length && cmd[i + 1] == '(') return true
                }
                continue
            }
            when (ch) {
                '\'' -> inSingle = true
                '"' -> inDouble = true
                ';', '|', '&', '>', '<', '`', '\n', '\r' -> return true
                '$' -> if (i + 1 < cmd.length && cmd[i + 1] == '(') return true
            }
        }
        return false
    }

    /** Splits a shell command on unquoted separators (; && || | & newline) so deny rules check every part. */
    fun splitCommandParts(cmd: String): List<String> {
        val parts = mutableListOf<String>()
        val buf = StringBuilder()
        var inSingle = false
        var inDouble = false
        var escaped = false
        var i = 0
        fun flush() {
            val p = buf.toString().trim()
            if (p.isNotEmpty()) parts += p
            buf.setLength(0)
        }
        while (i < cmd.length) {
            val ch = cmd[i]
            if (inSingle) {
                buf.append(ch)
                if (ch == '\'') inSingle = false
                i++; continue
            }
            if (escaped) {
                buf.append(ch)
                escaped = false
                i++; continue
            }
            if (ch == '\\') {
                buf.append(ch)
                escaped = true
                i++; continue
            }
            if (inDouble) {
                buf.append(ch)
                when {
                    ch == '"' -> inDouble = false
                    ch == '`' -> {
                        val end = findClosingBacktick(cmd, i + 1)
                        if (end > i) {
                            parts += cmd.substring(i + 1, end).trim()
                        }
                    }
                    ch == '$' && i + 1 < cmd.length && cmd[i + 1] == '(' -> {
                        val end = findClosingParen(cmd, i + 2)
                        if (end > i + 1) {
                            parts += splitCommandParts(cmd.substring(i + 2, end))
                        }
                    }
                }
                i++; continue
            }
            when (ch) {
                '\'' -> { inSingle = true; buf.append(ch); i++ }
                '"' -> { inDouble = true; buf.append(ch); i++ }
                '`' -> {
                    val end = findClosingBacktick(cmd, i + 1)
                    if (end > i) {
                        parts += splitCommandParts(cmd.substring(i + 1, end))
                        buf.append(cmd.substring(i, end + 1))
                        i = end + 1
                    } else {
                        buf.append(ch); i++
                    }
                }
                '$' -> {
                    if (i + 1 < cmd.length && cmd[i + 1] == '(') {
                        val end = findClosingParen(cmd, i + 2)
                        if (end > i + 1) {
                            parts += splitCommandParts(cmd.substring(i + 2, end))
                            buf.append(cmd.substring(i, end + 1))
                            i = end + 1
                        } else {
                            buf.append(ch); i++
                        }
                    } else {
                        buf.append(ch); i++
                    }
                }
                ';', '\n', '\r' -> { flush(); i++ }
                '|' -> { flush(); i += if (i + 1 < cmd.length && cmd[i + 1] == '|') 2 else 1 }
                '&' -> { flush(); i += if (i + 1 < cmd.length && cmd[i + 1] == '&') 2 else 1 }
                else -> { buf.append(ch); i++ }
            }
        }
        flush()
        return parts.filter { it.isNotBlank() }
    }

    private fun findClosingBacktick(cmd: String, start: Int): Int {
        var i = start
        while (i < cmd.length) {
            if (cmd[i] == '\\') { i += 2; continue }
            if (cmd[i] == '`') return i
            i++
        }
        return -1
    }

    private fun findClosingParen(cmd: String, start: Int): Int {
        var depth = 1
        var inSingle = false
        var inDouble = false
        var i = start
        while (i < cmd.length) {
            val ch = cmd[i]
            if (inSingle) {
                if (ch == '\'') inSingle = false
                i++; continue
            }
            if (ch == '\\') { i += 2; continue }
            if (inDouble) {
                if (ch == '"') inDouble = false
                i++; continue
            }
            when (ch) {
                '\'' -> inSingle = true
                '"' -> inDouble = true
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
            i++
        }
        return -1
    }
}
