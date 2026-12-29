package com.inyogeshwar.agentmt.feature.browser

import android.content.Context
import android.net.Uri
import com.inyogeshwar.agentmt.data.secure.SecretVault
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class SavedLogin(
    val id: String,
    val domain: String,
    val label: String,
    val usernameMask: String,
    val updatedAt: Long,
)

/**
 * Encrypted on-device credential vault for browser logins.
 * Plaintext usernames and passwords are encrypted with Android Keystore in [SecretVault]
 * and are NEVER returned to the AI agent; the agent only sees masked metadata and
 * can trigger blind autofill on matching domains.
 */
class BrowserCredentialStore(context: Context, private val vault: SecretVault) {
    private val prefs = context.getSharedPreferences("browser_logins", Context.MODE_PRIVATE)
    private val _logins = MutableStateFlow(readAll())
    val logins: StateFlow<List<SavedLogin>> = _logins.asStateFlow()

    private fun readAll(): List<SavedLogin> {
        val raw = prefs.getString(KEY_LIST, "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            SavedLogin(
                id = id,
                domain = o.optString("domain"),
                label = o.optString("label"),
                usernameMask = o.optString("usernameMask"),
                updatedAt = o.optLong("updatedAt", 0L),
            )
        }.sortedByDescending { it.updatedAt }
    }

    private fun writeAll(list: List<SavedLogin>) {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(
                JSONObject()
                    .put("id", item.id)
                    .put("domain", item.domain)
                    .put("label", item.label)
                    .put("usernameMask", item.usernameMask)
                    .put("updatedAt", item.updatedAt)
            )
        }
        prefs.edit().putString(KEY_LIST, arr.toString()).apply()
        _logins.value = list.sortedByDescending { it.updatedAt }
    }

    fun save(
        id: String? = null,
        domain: String,
        label: String,
        username: String,
        password: String,
    ): SavedLogin {
        val cleanDomain = normalizeDomain(domain)
        require(cleanDomain.isNotBlank()) { "Domain is required" }
        val entryId = id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString().take(8)
        val cleanLabel = label.trim().ifBlank { cleanDomain }
        val cleanUser = username.trim()

        if (cleanUser.isNotEmpty()) vault.put(userKey(entryId), cleanUser)
        if (password.isNotEmpty()) vault.put(passKey(entryId), password)

        val item = SavedLogin(
            id = entryId,
            domain = cleanDomain,
            label = cleanLabel,
            usernameMask = maskUsername(cleanUser),
            updatedAt = System.currentTimeMillis(),
        )
        val next = _logins.value.filterNot { it.id == entryId } + item
        writeAll(next)
        return item
    }

    fun delete(id: String) {
        vault.remove(userKey(id))
        vault.remove(passKey(id))
        writeAll(_logins.value.filterNot { it.id == id })
    }

    fun findById(id: String): SavedLogin? = _logins.value.firstOrNull { it.id == id }

    fun findForUrl(url: String): List<SavedLogin> {
        val host = extractHost(url)
        if (host.isBlank()) return emptyList()
        return _logins.value.filter { hostMatches(host, it.domain) }
    }

    fun matchesUrl(login: SavedLogin, url: String): Boolean {
        val host = extractHost(url)
        return host.isNotBlank() && hostMatches(host, login.domain)
    }

    /** Used only by BrowserController for direct WebView injection; never expose to LLM output. */
    internal fun decryptForAutofill(id: String): Pair<String, String>? {
        val u = vault.get(userKey(id)).orEmpty()
        val p = vault.get(passKey(id)).orEmpty()
        if (u.isBlank() && p.isBlank()) return null
        return u to p
    }

    /** Used only by the local Settings UI when the user explicitly taps reveal. */
    fun revealForUserUi(id: String): Pair<String, String> {
        return vault.get(userKey(id)).orEmpty() to vault.get(passKey(id)).orEmpty()
    }

    companion object {
        private const val KEY_LIST = "items"
        private fun userKey(id: String) = "blogin_u:$id"
        private fun passKey(id: String) = "blogin_p:$id"

        fun normalizeDomain(raw: String): String {
            val t = raw.trim().lowercase()
            if (t.isBlank()) return ""
            val withScheme = if (t.startsWith("http://") || t.startsWith("https://")) t else "https://$t"
            val host = runCatching { Uri.parse(withScheme).host }.getOrNull().orEmpty()
            return host.removePrefix("www.").ifBlank { t.substringBefore('/').removePrefix("www.") }
        }

        fun extractHost(url: String): String {
            return runCatching { Uri.parse(url).host?.lowercase()?.removePrefix("www.") }.getOrNull().orEmpty()
        }

        fun hostMatches(host: String, domain: String): Boolean {
            val h = host.lowercase().removePrefix("www.")
            val d = domain.lowercase().removePrefix("www.")
            return h == d || h.endsWith(".$d")
        }

        fun maskUsername(u: String): String {
            if (u.isBlank()) return "••••"
            val at = u.indexOf('@')
            return if (at > 1) {
                u.take(2) + "•••" + u.substring(at)
            } else if (u.length > 3) {
                u.take(2) + "•••" + u.takeLast(1)
            } else {
                "•••"
            }
        }
    }
}
