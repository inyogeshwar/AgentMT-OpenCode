package com.inyogeshwar.agentmt.data.secure

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores secrets (API keys, MCP tokens) encrypted with an AES-256-GCM key held in the Android Keystore.
 * Ciphertext lives in a private SharedPreferences file; plaintext never touches disk or logs.
 */
class SecretVault(context: Context) : SecretStore {
    private val prefs = context.getSharedPreferences("vault", Context.MODE_PRIVATE)

    /** Keystore lookups are IPC calls; cache the key handle so every request doesn't pay for one. */
    @Volatile private var cachedKey: SecretKey? = null

    private fun key(): SecretKey = cachedKey ?: synchronized(this) { cachedKey ?: loadKey().also { cachedKey = it } }

    private fun loadKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    override fun put(name: String, value: String) {
        val c = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val ct = c.doFinal(value.toByteArray(Charsets.UTF_8))
        val blob = Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)
        prefs.edit().putString(name, blob).apply()
    }

    override fun get(name: String): String? {
        val blob = prefs.getString(name, null) ?: return null
        return plain[name]?.takeIf { it.first == blob }?.second ?: runCatching {
            val (iv, ct) = blob.split(":").let { Base64.decode(it[0], Base64.NO_WRAP) to Base64.decode(it[1], Base64.NO_WRAP) }
            val c = Cipher.getInstance(TRANSFORM).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv)) }
            String(c.doFinal(ct), Charsets.UTF_8)
        }.getOrNull()?.also { plain[name] = blob to it }
    }

    /** Decrypted values in memory, keyed by their ciphertext so a put() or remove() invalidates them. */
    private val plain = java.util.concurrent.ConcurrentHashMap<String, Pair<String, String>>()

    override fun has(name: String) = prefs.contains(name)
    override fun names(): Set<String> = prefs.all.keys
    override fun remove(name: String) { plain.remove(name); prefs.edit().remove(name).apply() }

    /** Last four characters only, for display. */
    override fun hint(name: String): String? = get(name)?.let { if (it.length > 8) "••••" + it.takeLast(4) else "••••" }

    private companion object {
        const val ALIAS = "agentmt_vault_v1"
        const val TRANSFORM = "AES/GCM/NoPadding"
    }
}
