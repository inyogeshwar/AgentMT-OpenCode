package com.inyogeshwar.agentmt.data.secure

/**
 * Where API keys and tokens live. Android: [SecretVault] (AES-GCM key in the Android Keystore).
 * Desktop: an AES-GCM encrypted file in the app-data folder.
 */
interface SecretStore {
    fun put(name: String, value: String)
    fun get(name: String): String?
    fun has(name: String): Boolean
    fun names(): Set<String>
    fun remove(name: String)

    /** Last four characters only, for display. */
    fun hint(name: String): String? = get(name)?.let { if (it.length > 8) "••••" + it.takeLast(4) else "••••" }
}
