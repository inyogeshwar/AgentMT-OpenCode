package com.inyogeshwar.agentmt.data.db

/**
 * The DAOs the agent core needs. The Android app's Room [AppDatabase] and the desktop app's own Room database both
 * implement it, so [com.inyogeshwar.agentmt.agent.AgentEngine] and the router run unchanged on either.
 */
interface AgentDb {
    fun projects(): ProjectDao
    fun sessions(): SessionDao
    fun messages(): MessageDao
    fun runs(): RunDao
    fun providers(): ProviderDao
    fun rules(): RuleDao
    fun mcp(): McpDao
    fun credentials(): CredentialDao
    fun routing(): RoutingDao
    fun usage(): UsageDao
    fun tags(): TagDao
    fun plugins(): PluginDao
}
