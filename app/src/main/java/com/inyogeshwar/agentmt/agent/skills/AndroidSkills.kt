package com.inyogeshwar.agentmt.agent.skills

import android.content.Context

/**
 * Android SkillStore: skills bundled in assets/skills, user skills in filesDir/skills, plus skills from enabled
 * plugins and the project.
 */
private class AssetBuiltinSkills(private val context: Context) : BuiltinSkills {
    override fun list(): List<String> = runCatching {
        context.assets.list("skills").orEmpty()
            .filter { dir -> runCatching { context.assets.list("skills/$dir").orEmpty().contains("SKILL.md") }.getOrDefault(false) }
            .sorted()
    }.getOrDefault(emptyList())

    override fun read(path: String): String =
        context.assets.open(path).bufferedReader().use { it.readText() }
}

fun SkillStore(context: Context): SkillStore = SkillStore({ context.filesDir }, AssetBuiltinSkills(context))
