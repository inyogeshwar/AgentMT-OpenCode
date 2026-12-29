package com.inyogeshwar.agentmt.agent.tools

import com.inyogeshwar.agentmt.agent.llm.Http
import com.inyogeshwar.agentmt.agent.llm.await
import com.inyogeshwar.agentmt.data.secure.SecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder

/** Web search provider identifiers. Auto uses any saved key or falls back to free built-in web search. */
enum class SearchProvider(val label: String, val keyPrefix: String) {
    Auto("Auto (Free)", ""),
    Tavily("Tavily", "tvly-"),
    Exa("Exa", ""),
    Firecrawl("Firecrawl", "fc-"),
    Parallel("Parallel", ""),
    TinyFish("TinyFish", "");

    companion object {
        fun from(s: String?): SearchProvider = entries.firstOrNull { it.name.equals(s, true) } ?: Auto
    }
}

data class SearchResult(val title: String, val url: String, val snippet: String, val source: String = "")

/**
 * Web search engine: uses the user's configured paid provider key if available,
 * and seamlessly provides built-in zero-key search (DuckDuckGo / Bing / Wikipedia) otherwise.
 */
class WebSearch(
    private val vault: SecretStore,
    private val providerName: () -> String?,
) {
    val provider: SearchProvider get() = SearchProvider.from(providerName())
    val configured: Boolean get() = true
    private fun keyFor(p: SearchProvider): String? =
        if (p == SearchProvider.Auto) null else vault.get("search:${p.name}")?.trim()?.takeIf { it.isNotBlank() }

    suspend fun search(query: String, maxResults: Int = 6, domain: String? = null): List<SearchResult> = withContext(Dispatchers.IO) {
        val fullQuery = domain?.trim()?.takeIf { it.isNotBlank() }?.let { "site:$it $query" } ?: query
        val p = provider
        if (p != SearchProvider.Auto) {
            val k = keyFor(p)
            if (!k.isNullOrBlank()) {
                runCatching { searchWithProvider(p, k, fullQuery, maxResults) }
                    .getOrNull()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { return@withContext it }
            }
        } else {
            for (paid in listOf(SearchProvider.Tavily, SearchProvider.Exa, SearchProvider.Firecrawl, SearchProvider.Parallel, SearchProvider.TinyFish)) {
                val k = keyFor(paid) ?: continue
                runCatching { searchWithProvider(paid, k, fullQuery, maxResults) }
                    .getOrNull()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { return@withContext it }
            }
        }

        // Zero-key built-in web search cascade (DuckDuckGo HTML -> DuckDuckGo Lite -> Bing HTML -> DuckDuckGo IA + Wikipedia)
        val combined = LinkedHashMap<String, SearchResult>()
        fun addAll(items: List<SearchResult>) {
            for (item in items) {
                if (item.url.isBlank() || item.title.isBlank()) continue
                if (!combined.containsKey(item.url)) combined[item.url] = item
                if (combined.size >= maxResults) break
            }
        }

        runCatching { duckDuckGoHtml(fullQuery, maxResults) }.getOrNull()?.let(::addAll)
        if (combined.size < maxResults) {
            runCatching { duckDuckGoLite(fullQuery, maxResults) }.getOrNull()?.let(::addAll)
        }
        if (combined.size < maxResults) {
            runCatching { bingHtml(fullQuery, maxResults) }.getOrNull()?.let(::addAll)
        }
        if (combined.size < maxResults) {
            runCatching { duckDuckGoInstant(fullQuery, maxResults) }.getOrNull()?.let(::addAll)
        }
        if (combined.isEmpty() && (domain.isNullOrBlank() || domain.contains("wikipedia", true))) {
            runCatching { wikipediaSearch(query, maxResults) }.getOrNull()?.let(::addAll)
        }
        combined.values.take(maxResults)
    }

    private suspend fun searchWithProvider(p: SearchProvider, k: String, q: String, n: Int): List<SearchResult> = when (p) {
        SearchProvider.Tavily -> tavily(k, q, n)
        SearchProvider.Exa -> exa(k, q, n)
        SearchProvider.Firecrawl -> firecrawl(k, q, n)
        SearchProvider.Parallel -> parallel(k, q, n)
        SearchProvider.TinyFish -> tinyfish(k, q, n)
        SearchProvider.Auto -> emptyList()
    }

    private fun post(url: String, body: String, vararg headers: Pair<String, String>): Request =
        Request.Builder().url(url).post(body.toRequestBody(Http.JSON)).apply {
            headers.forEach { (a, b) -> header(a, b) }
        }.build()

    private fun getReq(url: String): Request = Request.Builder()
        .url(url)
        .header("User-Agent", "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36")
        .header("Accept-Language", "en-US,en;q=0.9")
        .get()
        .build()

    private fun parseArr(text: String, titleKey: String, urlKey: String, snippetKey: String, source: String): List<SearchResult> {
        val o = runCatching { JSONObject(text) }.getOrDefault(JSONObject())
        val arr = o.optJSONArray("results") ?: o.optJSONArray("data") ?: JSONArray()
        return (0 until arr.length()).map { arr.getJSONObject(it) }.map { r ->
            SearchResult(
                title = r.optString(titleKey).ifBlank { r.optString("title") },
                url = r.optString(urlKey),
                snippet = r.optString(snippetKey).ifBlank { r.optString("content") },
                source = source,
            )
        }.filter { it.url.isNotBlank() }
    }

    private suspend fun duckDuckGoHtml(q: String, n: Int): List<SearchResult> {
        val url = "https://html.duckduckgo.com/html/?q=${URLEncoder.encode(q, "UTF-8")}"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Referer", "https://html.duckduckgo.com/")
            .get()
            .build()
        val html = Http.client.newCall(req).await().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            resp.body?.string().orEmpty()
        }
        val out = ArrayList<SearchResult>()
        val blockRegex = Regex("""<div[^>]*class="[^"]*result__body[^"]*"[^>]*>(.*?)</div>\s*</div>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val linkRegex = Regex("""<a[^>]*class="[^"]*result__a[^"]*"[^>]*href="([^"]+)"[^>]*>(.*?)</a>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val snipRegex = Regex("""class="[^"]*result__snippet[^"]*"[^>]*>(.*?)</(?:a|div|span)>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))

        val blocks = blockRegex.findAll(html).toList()
        if (blocks.isNotEmpty()) {
            for (b in blocks) {
                if (out.size >= n) break
                val body = b.groupValues[1]
                val m = linkRegex.find(body) ?: continue
                val resolvedUrl = resolveDdgUrl(unescapeHtml(m.groupValues[1]))
                val title = cleanHtmlText(m.groupValues[2])
                val snip = snipRegex.find(body)?.let { cleanHtmlText(it.groupValues[1]) }.orEmpty()
                if (resolvedUrl.startsWith("http") && title.isNotBlank()) {
                    out += SearchResult(title = title, url = resolvedUrl, snippet = snip, source = "DuckDuckGo")
                }
            }
            if (out.isNotEmpty()) return out
        }

        val links = linkRegex.findAll(html).toList()
        for (i in links.indices) {
            if (out.size >= n) break
            val m = links[i]
            val resolvedUrl = resolveDdgUrl(unescapeHtml(m.groupValues[1]))
            val title = cleanHtmlText(m.groupValues[2])
            if (resolvedUrl.startsWith("http") && title.isNotBlank()) {
                out += SearchResult(title = title, url = resolvedUrl, snippet = "", source = "DuckDuckGo")
            }
        }
        return out
    }

    private suspend fun duckDuckGoLite(q: String, n: Int): List<SearchResult> {
        val url = "https://lite.duckduckgo.com/lite/?q=${URLEncoder.encode(q, "UTF-8")}"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Referer", "https://lite.duckduckgo.com/")
            .get()
            .build()
        val html = Http.client.newCall(req).await().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            resp.body?.string().orEmpty()
        }
        val out = ArrayList<SearchResult>()
        val linkRegex = Regex("""<a[^>]*class=['"]result-link['"][^>]*href=['"]([^'"]+)['"][^>]*>(.*?)</a>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val snipRegex = Regex("""<td[^>]*class=['"]result-snippet['"][^>]*>(.*?)</td>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val matches = linkRegex.findAll(html).toList()
        for (i in matches.indices) {
            if (out.size >= n) break
            val m = matches[i]
            val href = resolveDdgUrl(unescapeHtml(m.groupValues[1]))
            val title = cleanHtmlText(m.groupValues[2])
            val startIdx = m.range.last
            val endIdx = matches.getOrNull(i + 1)?.range?.first ?: html.length
            val seg = html.substring(startIdx, minOf(endIdx, startIdx + 1600))
            val snip = snipRegex.find(seg)?.let { cleanHtmlText(it.groupValues[1]) }.orEmpty()
            if (href.startsWith("http") && title.isNotBlank()) {
                out += SearchResult(title = title, url = href, snippet = snip, source = "DuckDuckGo")
            }
        }
        return out
    }

    private suspend fun bingHtml(q: String, n: Int): List<SearchResult> {
        val url = "https://www.bing.com/search?q=${URLEncoder.encode(q, "UTF-8")}&setlang=en"
        val html = Http.client.newCall(getReq(url)).await().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            resp.body?.string().orEmpty()
        }
        val out = ArrayList<SearchResult>()
        val blockRegex = Regex("""<li[^>]*class="[^"]*b_algo[^"]*"[^>]*>(.*?)</li>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val anchorRegex = Regex("""<h2[^>]*>.*?<a[^>]*href="(https?://[^"]+)"[^>]*>(.*?)</a>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val pRegex = Regex("""<div[^>]*class="[^"]*b_caption[^"]*"[^>]*>.*?<p[^>]*>(.*?)</p>|<p[^>]*>(.*?)</p>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        for (block in blockRegex.findAll(html)) {
            if (out.size >= n) break
            val b = block.groupValues[1]
            val a = anchorRegex.find(b) ?: continue
            val href = resolveBingUrl(unescapeHtml(a.groupValues[1]))
            val title = cleanHtmlText(a.groupValues[2])
            val pm = pRegex.find(b)
            val snip = pm?.let { cleanHtmlText(it.groupValues[1].ifBlank { it.groupValues[2] }) }.orEmpty()
            if (href.startsWith("http") && title.isNotBlank()) {
                out += SearchResult(title = title, url = href, snippet = snip, source = "Bing")
            }
        }
        return out
    }

    private suspend fun duckDuckGoInstant(q: String, n: Int): List<SearchResult> {
        val url = "https://api.duckduckgo.com/?q=${URLEncoder.encode(q, "UTF-8")}&format=json&no_html=1&skip_disambig=1"
        val body = Http.client.newCall(getReq(url)).await().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            resp.body?.string().orEmpty()
        }
        val o = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val out = ArrayList<SearchResult>()
        val absUrl = o.optString("AbstractURL")
        val absText = o.optString("AbstractText")
        val heading = o.optString("Heading")
        if (absUrl.isNotBlank() && absText.isNotBlank()) {
            out += SearchResult(title = heading.ifBlank { q }, url = absUrl, snippet = absText, source = "DuckDuckGo")
        }
        val topics = o.optJSONArray("RelatedTopics") ?: JSONArray()
        for (i in 0 until topics.length()) {
            if (out.size >= n) break
            val t = topics.optJSONObject(i) ?: continue
            val u = t.optString("FirstURL")
            val txt = t.optString("Text")
            if (u.isNotBlank() && txt.isNotBlank()) {
                out += SearchResult(title = txt.substringBefore(" - ").take(90), url = u, snippet = txt, source = "DuckDuckGo")
            }
        }
        return out
    }

    private suspend fun wikipediaSearch(q: String, n: Int): List<SearchResult> {
        val url = "https://en.wikipedia.org/w/api.php?action=query&list=search&format=json&utf8=1&srlimit=$n&srsearch=${URLEncoder.encode(q, "UTF-8")}"
        val body = Http.client.newCall(getReq(url)).await().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            resp.body?.string().orEmpty()
        }
        val arr = runCatching { JSONObject(body).getJSONObject("query").getJSONArray("search") }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val title = o.optString("title")
            val snip = cleanHtmlText(o.optString("snippet"))
            if (title.isBlank()) null
            else SearchResult(
                title = title,
                url = "https://en.wikipedia.org/wiki/${URLEncoder.encode(title.replace(' ', '_'), "UTF-8")}",
                snippet = snip,
                source = "Wikipedia",
            )
        }
    }

    private suspend fun tavily(k: String, q: String, n: Int): List<SearchResult> {
        val body = JSONObject().put("query", q).put("max_results", n).put("search_depth", "basic")
            .put("api_key", k).toString()
        val r = Http.client.newCall(post("https://api.tavily.com/search", body)).await()
        return r.use { resp ->
            val t = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("Tavily HTTP ${resp.code}: ${t.take(200)}")
            parseArr(t, "title", "url", "content", "Tavily")
        }
    }

    private suspend fun exa(k: String, q: String, n: Int): List<SearchResult> {
        val body = JSONObject().put("query", q).put("numResults", n).toString()
        val r = Http.client.newCall(post("https://api.exa.ai/search", body, "x-api-key" to k)).await()
        return r.use { resp ->
            val t = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("Exa HTTP ${resp.code}: ${t.take(200)}")
            val o = runCatching { JSONObject(t) }.getOrDefault(JSONObject())
            val arr = o.optJSONArray("results") ?: JSONArray()
            (0 until arr.length()).map { arr.getJSONObject(it) }.map { x ->
                SearchResult(x.optString("title"), x.optString("url"), x.optString("text"), "Exa")
            }.filter { it.url.isNotBlank() }
        }
    }

    private suspend fun firecrawl(k: String, q: String, n: Int): List<SearchResult> {
        val body = JSONObject().put("query", q).put("limit", n).toString()
        val r = Http.client.newCall(post("https://api.firecrawl.dev/v1/search", body, "Authorization" to "Bearer $k")).await()
        return r.use { resp ->
            val t = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("Firecrawl HTTP ${resp.code}: ${t.take(200)}")
            parseArr(t, "title", "url", "description", "Firecrawl")
        }
    }

    private suspend fun parallel(k: String, q: String, n: Int): List<SearchResult> {
        val body = JSONObject().put("query", q).put("max_results", n).toString()
        val r = Http.client.newCall(post("https://api.parallel.ai/v1/search", body, "x-api-key" to k)).await()
        return r.use { resp ->
            val t = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("Parallel HTTP ${resp.code}: ${t.take(200)}")
            parseArr(t, "title", "url", "excerpt", "Parallel")
        }
    }

    private suspend fun tinyfish(k: String, q: String, n: Int): List<SearchResult> {
        val body = JSONObject().put("query", q).put("limit", n).toString()
        val r = Http.client.newCall(post("https://api.tinyfish.io/v1/search", body, "Authorization" to "Bearer $k")).await()
        return r.use { resp ->
            val t = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("TinyFish HTTP ${resp.code}: ${t.take(200)}")
            parseArr(t, "title", "url", "snippet", "TinyFish")
        }
    }

    private companion object {
        fun resolveBingUrl(href: String): String {
            if (!href.contains("bing.com/ck/a", true)) return href
            val uParam = href.substringAfter("u=", "").substringBefore('&')
            if (uParam.startsWith("a1") && uParam.length > 2) {
                val b64 = uParam.drop(2).replace('-', '+').replace('_', '/')
                val padded = b64 + "=".repeat((4 - b64.length % 4) % 4)
                runCatching {
                    val decoded = String(java.util.Base64.getMimeDecoder().decode(padded), Charsets.UTF_8)
                    if (decoded.startsWith("http")) return decoded
                }
            }
            return href
        }

        fun resolveDdgUrl(href: String): String {
            val h = if (href.startsWith("//")) "https:$href" else href
            val idx = h.indexOf("uddg=")
            if (idx >= 0) {
                val encoded = h.substring(idx + 5).substringBefore('&')
                runCatching { return URLDecoder.decode(encoded, "UTF-8") }
            }
            return h
        }

        fun unescapeHtml(s: String): String = s
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")

        fun cleanHtmlText(s: String): String = unescapeHtml(s.replace(Regex("<[^>]+>"), " "))
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}

/** Agent tool: search the web (works out-of-the-box for free, or uses a configured provider key). */
class WebSearchTool(private val search: WebSearch) : Tool {
    override val name = "web_search"
    override val kind = ToolKind.Network
    override val description = "Search the web for current information, docs, answers, or URLs. " +
        "Works out-of-the-box with zero API key (built-in DuckDuckGo/Bing/Wikipedia), or uses your configured search provider key if set. " +
        "Returns titles, URLs, and snippets. Use web_fetch afterwards to read a specific result in full."
    override val schema = schema(
        p("query", "string", "The search query"),
        p("domain", "string", "Optional domain filter, e.g. developer.android.com or github.com"),
        p("max_results", "integer", "Number of results (1-10, default 6)"),
        required = listOf("query"))
    override fun target(args: JSONObject) = args.optString("query")
    override fun summary(args: JSONObject) = "Searched: ${target(args).take(70)}"

    override suspend fun run(args: JSONObject, ctx: ToolContext): ToolResult = withContext(Dispatchers.IO) {
        val q = args.optString("query").trim()
        if (q.isEmpty()) return@withContext ToolResult("query is required", true)
        val domain = args.optString("domain").trim().takeIf { it.isNotBlank() }
        val n = args.optInt("max_results", 6).coerceIn(1, 10)
        try {
            val results = search.search(q, n, domain)
            if (results.isEmpty()) return@withContext ToolResult("No results found for: $q")
            val via = results.firstOrNull()?.source?.ifBlank { null } ?: search.provider.label
            val text = buildString {
                append("Search results for \"").append(q).append("\" (via ").append(via).append("):\n\n")
                results.forEachIndexed { i, r ->
                    append(i + 1).append(". ").append(r.title).append("\n")
                    append("   ").append(r.url).append("\n")
                    if (r.snippet.isNotBlank()) append("   ").append(r.snippet.take(450)).append("\n")
                    append("\n")
                }
                append("Use web_fetch on any URL above to read the full page.")
            }
            ToolResult(text)
        } catch (e: Exception) {
            ToolResult("Web search failed: ${e.message ?: e.javaClass.simpleName}", true)
        }
    }
}
