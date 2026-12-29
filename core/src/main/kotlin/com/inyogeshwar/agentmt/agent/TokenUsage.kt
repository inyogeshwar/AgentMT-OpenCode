package com.inyogeshwar.agentmt.agent

import com.inyogeshwar.agentmt.data.db.MessageEntity

/** Token counts, costs and context-window estimates shown in chat (shared with the desktop app). */
object TokenUsage {
    data class Turn(val input: Long, val output: Long, val cached: Long, val calls: Int, val model: String?) {
        val total get() = input + output
    }

    /** Sums the assistant rows of the turn that ends at [endIndex] (back to the previous user row). */
    fun turnAt(rows: List<MessageEntity>, endIndex: Int): Turn? {
        var i = endIndex; var inp = 0L; var out = 0L; var cached = 0L; var calls = 0; var model: String? = null
        while (i >= 0 && rows[i].role != "user") {
            val m = rows[i]
            if (m.role == "assistant" && (m.inputTokens > 0 || m.outputTokens > 0)) {
                inp += m.inputTokens; out += m.outputTokens; cached += m.cachedTokens; calls++
                if (model == null) model = m.model
            }
            i--
        }
        return if (calls == 0) null else Turn(inp, out, cached, calls, model)
    }

    /** Dollar cost from the bundled catalog's prices, or null when the model or its prices are unknown. */
    fun cost(model: String?, input: Long, output: Long, cached: Long): Double? {
        val m = model?.let { ProviderCatalog.model(it) } ?: return null
        if (m.inPrice == 0.0 && m.outPrice == 0.0) return 0.0
        val fresh = (input - cached).coerceAtLeast(0)
        val cacheRate = if (m.cacheRead > 0) m.cacheRead else m.inPrice
        return (fresh * m.inPrice + cached * cacheRate + output * m.outPrice) / 1_000_000.0
    }

    fun short(n: Long): String = when {
        n < 1000 -> n.toString()
        n < 100_000 -> "%.1fk".format(java.util.Locale.US, n / 1000.0).replace(".0k", "k")
        n < 1_000_000 -> "${n / 1000}k"
        else -> "%.2fM".format(java.util.Locale.US, n / 1_000_000.0).trimEnd('0').trimEnd('.') .let { if (it.endsWith("M")) it else it + "M" }
    }

    fun money(d: Double): String = when {
        d == 0.0 -> "free"
        d < 0.01 -> "<$0.01"
        else -> "$" + "%.2f".format(java.util.Locale.US, d)
    }

    /** Context window of [model] from the provider's own metadata first ([metaCtx]), then the catalog. */
    fun window(model: String?, metaCtx: Int? = null): Int? = metaCtx?.takeIf { it > 0 } ?: model?.let { ProviderCatalog.model(it)?.context?.takeIf { c -> c > 0 } }

    data class Slice(val label: String, val tokens: Long)
    data class Context(val used: Long, val window: Int?, val slices: List<Slice>, val measured: Boolean) {
        val fraction: Float? get() = window?.let { (used.toFloat() / it).coerceIn(0f, 1f) }
    }

    /**
     * What the next request will roughly carry. When the last call reported its input tokens that is the measured size;
     * otherwise it is estimated at ~4 characters per token. Slices split the transcript since the last summary.
     */
    fun context(rows: List<MessageEntity>, window: Int?): Context {
        val summary = rows.lastOrNull { it.role == "summary" }
        val from = summary?.toolCallId?.toLongOrNull() ?: Long.MIN_VALUE
        val live = rows.filter { it.role != "summary" && it.id >= from }
        fun tok(chars: Long) = (chars + 3) / 4
        val chat = tok(live.filter { it.role == "user" || it.role == "assistant" }.sumOf { it.text.length.toLong() })
        val calls = tok(live.sumOf { (it.toolCallsJson?.length ?: 0).toLong() })
        val tools = tok(live.filter { it.role == "tool" }.sumOf { minOf(it.text.length, 12_000).toLong() })
        val sum = tok((summary?.text?.length ?: 0).toLong())
        val estimate = chat + calls + tools + sum
        val lastIn = rows.lastOrNull { it.role == "assistant" && it.inputTokens > 0 }
        // A measured size only counts if nothing was compacted after it.
        val measured = lastIn != null && (summary == null || lastIn.id > summary.id)
        val used = if (measured) maxOf(lastIn!!.inputTokens + lastIn.outputTokens, estimate) else estimate
        val slices = buildList {
            add(Slice("Chat messages", chat))
            if (calls + tools > 0) add(Slice("Tool calls & results", calls + tools))
            if (sum > 0) add(Slice("Summary of earlier messages", sum))
            val rest = used - estimate
            if (rest > 0) add(Slice("System prompt, tools & skills", rest))
        }
        return Context(used, window, slices, measured)
    }
}
