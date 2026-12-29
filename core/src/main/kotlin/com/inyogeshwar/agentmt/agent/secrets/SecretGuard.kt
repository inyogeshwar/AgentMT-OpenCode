package com.inyogeshwar.agentmt.agent.secrets

import com.inyogeshwar.agentmt.data.secure.SecretStore
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.ln

/**
 * Keeps keys the user pastes into chat out of the model's hands.
 *
 * Before a message is stored or sent, [protect] finds API keys and tokens, saves each one to the encrypted vault and puts
 * a `{{secret:name}}` placeholder in its place. The model only ever sees the placeholder. Tools get real values through
 * [resolve]/[resolveArgs] at the moment they run, on the device, and anything a tool prints back is passed through [mask]
 * before it reaches history, logs or exports.
 */
object SecretGuard {
    /** Vault names of user-pasted secrets carry this prefix, so they never collide with provider keys. */
    const val PREFIX = "user.secret."
    private val PLACEHOLDER = Regex("""\{\{secret:([a-z0-9_]{1,48})\}\}""")

    data class Kind(val id: String, val label: String, val regex: Regex)

    /** Known shapes, most specific first (sk-ant- and sk-or- before plain sk-). */
    val kinds = listOf(
        Kind("anthropic_key", "Anthropic key", Regex("""sk-ant-[A-Za-z0-9_\-]{20,}""")),
        Kind("openrouter_key", "OpenRouter key", Regex("""sk-or-(?:v1-)?[A-Za-z0-9]{20,}""")),
        Kind("openai_key", "OpenAI key", Regex("""sk-(?:proj-|svcacct-|admin-)?[A-Za-z0-9_\-]{20,}""")),
        Kind("google_key", "Google API key", Regex("""AIza[0-9A-Za-z_\-]{35}""")),
        Kind("github_token", "GitHub token", Regex("""(?:ghp|gho|ghu|ghs|ghr)_[A-Za-z0-9]{30,}|github_pat_[A-Za-z0-9_]{40,}""")),
        Kind("aws_key", "AWS access key", Regex("""(?:AKIA|ASIA)[0-9A-Z]{16}""")),
        Kind("slack_token", "Slack token", Regex("""xox[abposr]-[A-Za-z0-9\-]{10,}""")),
        Kind("hf_token", "Hugging Face token", Regex("""hf_[A-Za-z0-9]{30,}""")),
        Kind("groq_key", "Groq key", Regex("""gsk_[A-Za-z0-9]{40,}""")),
    )
    private val generic = Kind("secret", "Secret", Regex("""(?<![A-Za-z0-9_\-/.+=])[A-Za-z0-9_\-+/=]{32,256}(?![A-Za-z0-9_\-/.+=])"""))

    data class Found(val start: Int, val end: Int, val value: String, val kind: Kind)
    data class Saved(val name: String, val label: String, val value: String, val fresh: Boolean = true) {
        val placeholder get() = "{{secret:$name}}"
    }
    data class Protected(val text: String, val saved: List<Saved>)

    /** Every secret-looking span in [text], left to right, without overlaps. Placeholders and fenced ```code``` stay. */
    fun detect(text: String): List<Found> {
        val out = ArrayList<Found>()
        fun free(s: Int, e: Int) = out.none { s < it.end && e > it.start }
        for (k in kinds) k.regex.findAll(text).forEach { m ->
            if (free(m.range.first, m.range.last + 1)) out += Found(m.range.first, m.range.last + 1, m.value, k)
        }
        generic.regex.findAll(text).forEach { m ->
            val v = m.value.trimEnd('=', '.')
            if (free(m.range.first, m.range.last + 1) && looksRandom(v)) out += Found(m.range.first, m.range.first + v.length, v, generic)
        }
        return out.sortedBy { it.start }
    }

    /** High entropy, mixed letters and digits, not a plain hex hash or a word path. */
    fun looksRandom(s: String): Boolean {
        if (s.length < 32) return false
        if (s.all { it.isDigit() || it in 'a'..'f' } || s.all { it.isDigit() || it in 'A'..'F' }) return false // git SHA, md5…
        if (s.count { it == '/' } > 2) return false
        val hasDigit = s.any { it.isDigit() }; val hasUpper = s.any { it.isUpperCase() }; val hasLower = s.any { it.isLowerCase() }
        if (!(hasDigit && hasLower && hasUpper)) return false
        return entropy(s) >= 4.2
    }

    fun entropy(s: String): Double {
        val counts = s.groupingBy { it }.eachCount().values
        return counts.sumOf { c -> val p = c.toDouble() / s.length; -p * ln(p) / ln(2.0) }
    }

    /** Replaces each detected secret with a placeholder and stores the value in [store]. Same value → same name. */
    fun protect(text: String, store: SecretStore): Protected {
        val found = detect(text)
        if (found.isEmpty()) return Protected(text, emptyList())
        val existing = userSecrets(store)
        val saved = LinkedHashMap<String, Saved>()
        val sb = StringBuilder(); var last = 0
        for (f in found) {
            val known = saved[f.value] ?: existing.entries.firstOrNull { it.value == f.value }?.let { Saved(it.key, f.kind.label, f.value, fresh = false) }
            val s = known ?: run {
                var name = f.kind.id; var n = 2
                while (store.has(PREFIX + name) || saved.values.any { it.name == name }) name = "${f.kind.id}_${n++}"
                store.put(PREFIX + name, f.value)
                Saved(name, f.kind.label, f.value)
            }
            saved[f.value] = s
            sb.append(text, last, f.start).append(s.placeholder); last = f.end
        }
        sb.append(text, last, text.length)
        return Protected(sb.toString(), saved.values.toList())
    }

    /** name → value of every pasted secret in the vault. */
    fun userSecrets(store: SecretStore): Map<String, String> =
        store.names().filter { it.startsWith(PREFIX) }.mapNotNull { n -> store.get(n)?.let { n.removePrefix(PREFIX) to it } }.toMap()

    /** Puts real values back for local execution. Unknown names stay as placeholders. */
    fun resolve(text: String, store: SecretStore): String {
        if (!text.contains("{{secret:")) return text
        return PLACEHOLDER.replace(text) { m -> store.get(PREFIX + m.groupValues[1]) ?: m.value }
    }

    fun resolveArgs(args: JSONObject, store: SecretStore): JSONObject {
        if (!args.toString().contains("{{secret:")) return args
        fun walk(v: Any?): Any? = when (v) {
            is String -> resolve(v, store)
            is JSONObject -> JSONObject().also { o -> v.keys().forEach { k -> o.put(k as String, walk(v.get(k))) } }
            is JSONArray -> JSONArray().also { a -> for (i in 0 until v.length()) a.put(walk(v.get(i))) }
            else -> v
        }
        return walk(args) as JSONObject
    }

    /**
     * For anything leaving the tool sandbox (results, history, logs, exports): pasted secrets become their placeholder,
     * other vault values become dots, and any fresh key-shaped string is masked too.
     */
    fun mask(text: String?, store: SecretStore): String? {
        if (text.isNullOrEmpty()) return text
        var out: String = text
        userSecrets(store).entries.sortedByDescending { it.value.length }.forEach { (n, v) -> if (v.length >= 6) out = out.replace(v, "{{secret:$n}}") }
        store.names().filter { !it.startsWith(PREFIX) }.forEach { n ->
            runCatching { store.get(n)?.takeIf { it.length >= 6 }?.let { out = out.replace(it, "••••••") } }
        }
        return redactPatterns(out)
    }

    /** Masks key-shaped strings by pattern alone (no vault), e.g. for an exported log. Generic entropy is not used here. */
    fun redactPatterns(text: String): String {
        var out = text
        kinds.forEach { k -> out = k.regex.replace(out) { m -> m.value.take(6) + "…[redacted]" } }
        return out
    }

    /** Undo: removes the saved values from the vault and returns [text] with the raw values back in place. */
    fun undo(text: String, saved: List<Saved>, store: SecretStore): String {
        var out = text
        saved.forEach { s -> out = out.replace(s.placeholder, s.value); if (s.fresh) store.remove(PREFIX + s.name) }
        return out
    }
}
