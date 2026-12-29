package com.inyogeshwar.agentmt.data.secure

/** Masks any stored secret that an upstream error or exception might echo back. */
object Secrets {
    fun redact(text: String?, vault: SecretStore): String? {
        if (text.isNullOrEmpty()) return text
        var out: String = text ?: return null
        vault.names().forEach { name ->
            runCatching {
                val secret: String = vault.get(name) ?: return@runCatching
                if (secret.length >= 6) out = out.replace(secret, "••••••")
            }
        }
        return out
    }
}
