package com.inyogeshwar.agentmt.feature.browser

import android.webkit.CookieManager
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Parses cookies from Netscape (`cookies.txt`), JSON (`Cookie-Editor` / `EditThisCookie`
 * array or `{"cookies":[...]}`), or raw `Cookie:` header strings and writes them into
 * Chromium's [CookieManager] with valid RFC-1123 attributes.
 */
object CookieImporter {

    data class ParsedCookie(
        val targetUrl: String,
        val setCookieHeader: String,
    )

    private val httpDateFormat: SimpleDateFormat
        get() = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("GMT")
        }

    fun parseCookies(raw: String, fallbackUrl: String = "https://google.com"): List<ParsedCookie> {
        val text = raw.trim()
        if (text.isBlank()) return emptyList()
        return when {
            text.startsWith("[") || text.startsWith("{") -> parseJson(text, fallbackUrl)
            text.lineSequence().any {
                val t = it.trim()
                t.startsWith("# Netscape") || t.startsWith("# HTTP Cookie") || t.split('\t').size >= 7
            } -> parseNetscape(text)
            else -> parseHeaderString(text, fallbackUrl)
        }
    }

    fun importToWebView(raw: String, fallbackUrl: String = "https://google.com"): Int {
        val parsed = parseCookies(raw, fallbackUrl)
        if (parsed.isEmpty()) return 0
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        parsed.forEach { cm.setCookie(it.targetUrl, it.setCookieHeader) }
        cm.flush()
        return parsed.size
    }

    private fun parseNetscape(text: String): List<ParsedCookie> {
        val out = ArrayList<ParsedCookie>()
        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trimEnd('\r')
            if (line.isBlank()) return@forEach
            val httpOnly = line.startsWith("#HttpOnly_", ignoreCase = true)
            if (line.startsWith("#") && !httpOnly) return@forEach
            val fields = line.split('\t')
            if (fields.size < 7) return@forEach
            val rawDomain = fields[0].removePrefix("#HttpOnly_").removePrefix("#httponly_").trim()
            val includeSubdomains = fields[1].equals("TRUE", ignoreCase = true)
            val path = fields[2].ifBlank { "/" }
            val secure = fields[3].equals("TRUE", ignoreCase = true)
            val expirySec = fields[4].trim().toDoubleOrNull()?.toLong() ?: 0L
            val name = fields[5].trim()
            val value = fields[6]
            if (rawDomain.isBlank() || name.isBlank()) return@forEach
            out += buildEntry(
                rawDomain = rawDomain,
                name = name,
                value = value,
                path = path,
                secure = secure,
                httpOnly = httpOnly,
                expirySec = expirySec,
                hostOnly = !includeSubdomains && !rawDomain.startsWith("."),
                sameSite = null,
            )
        }
        return out
    }

    private fun parseJson(text: String, fallbackUrl: String): List<ParsedCookie> {
        val arr = runCatching {
            if (text.startsWith("[")) JSONArray(text)
            else JSONObject(text).optJSONArray("cookies") ?: JSONArray().apply { put(JSONObject(text)) }
        }.getOrNull() ?: return emptyList()
        val fallbackHost = runCatching { URI(fallbackUrl).host.orEmpty() }.getOrDefault("")
        val out = ArrayList<ParsedCookie>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val name = obj.optString("name").trim()
            val value = obj.optString("value")
            val rawDomain = obj.optString("domain").trim().ifBlank { fallbackHost }
            if (name.isBlank() || rawDomain.isBlank()) continue
            val path = obj.optString("path", "/").ifBlank { "/" }
            val secure = obj.optBoolean("secure", false)
            val httpOnly = obj.optBoolean("httpOnly", false)
            val hostOnly = obj.optBoolean("hostOnly", !rawDomain.startsWith("."))
            val expirySec = if (obj.has("expirationDate") && !obj.isNull("expirationDate")) {
                val raw = obj.optDouble("expirationDate", 0.0).toLong()
                if (raw > 10_000_000_000L) raw / 1000L else raw
            } else {
                0L
            }
            val sameSite = if (!obj.isNull("sameSite")) {
                obj.optString("sameSite").takeIf { it.isNotBlank() && it != "unspecified" && it != "null" }
            } else {
                null
            }
            out += buildEntry(
                rawDomain = rawDomain,
                name = name,
                value = value,
                path = path,
                secure = secure,
                httpOnly = httpOnly,
                expirySec = expirySec,
                hostOnly = hostOnly,
                sameSite = sameSite,
            )
        }
        return out
    }

    private fun parseHeaderString(text: String, fallbackUrl: String): List<ParsedCookie> {
        val parsedFallback = runCatching { URI(fallbackUrl) }.getOrNull()
        val host = parsedFallback?.host.orEmpty().ifBlank { "google.com" }
        val scheme = parsedFallback?.scheme.orEmpty().ifBlank { "https" }
        val targetUrl = "$scheme://$host"
        val cleaned = text.removePrefix("Cookie:").removePrefix("cookie:").trim()
        val out = ArrayList<ParsedCookie>()
        cleaned.split(';').forEach { part ->
            val trimmed = part.trim()
            val eq = trimmed.indexOf('=')
            if (eq <= 0) return@forEach
            val name = trimmed.substring(0, eq).replace("\r", "").replace("\n", "").trim()
            val value = trimmed.substring(eq + 1).replace("\r", "").replace("\n", "").trim()
            if (name.isBlank()) return@forEach
            val isHostPrefix = name.startsWith("__Host-")
            val isSecure = isHostPrefix || name.startsWith("__Secure-") || scheme == "https"
            val header = buildString {
                append(name).append('=').append(value).append("; Path=/")
                if (isSecure) append("; Secure")
            }
            out += ParsedCookie(targetUrl = targetUrl, setCookieHeader = header)
        }
        return out
    }

    private fun buildEntry(
        rawDomain: String,
        name: String,
        value: String,
        path: String,
        secure: Boolean,
        httpOnly: Boolean,
        expirySec: Long,
        hostOnly: Boolean,
        sameSite: String?,
    ): ParsedCookie {
        val cleanHost = rawDomain.replace("\r", "").replace("\n", "").trimStart('.')
        val cleanName = name.replace("\r", "").replace("\n", "").trim()
        val cleanValue = value.replace("\r", "").replace("\n", "")
        val isHostCookie = cleanName.startsWith("__Host-")
        val isSecurePrefix = cleanName.startsWith("__Secure-")
        val normalizedSameSite = when (sameSite?.lowercase(Locale.US)) {
            "no_restriction", "none" -> "None"
            "lax" -> "Lax"
            "strict" -> "Strict"
            else -> null
        }
        val effectiveSecure = secure || isHostCookie || isSecurePrefix || normalizedSameSite == "None"
        val effectivePath = if (isHostCookie) "/" else path.replace("\r", "").replace("\n", "").ifBlank { "/" }
        val safeExpirySec = expirySec.coerceIn(0L, 4_102_444_800L)
        val targetUrl = if (effectiveSecure || !cleanHost.equals("localhost", ignoreCase = true)) {
            "https://$cleanHost"
        } else {
            "http://$cleanHost"
        }
        val header = buildString {
            append(cleanName).append('=').append(cleanValue)
            append("; Path=").append(effectivePath)
            // Chromium rejects __Host- cookies that include a Domain attribute or omit Secure.
            if (!isHostCookie && (!hostOnly || rawDomain.startsWith("."))) {
                append("; Domain=").append(cleanHost)
            }
            if (effectiveSecure) append("; Secure")
            if (httpOnly) append("; HttpOnly")
            if (safeExpirySec > 0L) {
                append("; Expires=").append(httpDateFormat.format(Date(safeExpirySec * 1000L)))
            }
            if (normalizedSameSite != null) {
                append("; SameSite=").append(normalizedSameSite)
            }
        }
        return ParsedCookie(targetUrl = targetUrl, setCookieHeader = header)
    }
}
