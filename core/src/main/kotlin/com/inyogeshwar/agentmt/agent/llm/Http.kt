package com.inyogeshwar.agentmt.agent.llm

import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Callback
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object Http {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.MINUTES)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    val JSON = "application/json; charset=utf-8".toMediaType()

    private val warmed = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /**
     * Opens (and pools) a connection to [baseUrl]'s host so the next streaming request skips DNS, TCP and TLS setup.
     * At most once every 2 minutes per host; errors are ignored. Blocking: call from an IO thread.
     */
    fun prewarm(baseUrl: String) {
        val url = runCatching { java.net.URI(baseUrl.trim()) }.getOrNull() ?: return
        if (url.scheme != "https" && url.scheme != "http" || url.host.isNullOrBlank()) return
        val origin = "${url.scheme}://${url.host}${if (url.port > 0) ":${url.port}" else ""}/"
        val now = System.currentTimeMillis()
        val last = warmed[origin]
        if (last != null && now - last < 120_000) return
        warmed[origin] = now
        runCatching {
            client.newBuilder().callTimeout(6, TimeUnit.SECONDS).build()
                .newCall(Request.Builder().url(origin).head().header("User-Agent", "AgentMT").build()).execute().close()
        }
    }

    fun post(url: String, body: String, headers: Map<String, String>): Request =
        Request.Builder().url(url).post(body.toRequestBody(JSON)).apply { headers.forEach { (k, v) -> header(k, v) } }.build()

    fun get(url: String, headers: Map<String, String>): Request =
        Request.Builder().url(url).get().apply { headers.forEach { (k, v) -> header(k, v) } }.build()
}

/** Executes a call and cancels it if the coroutine is cancelled. */
suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    val response = java.util.concurrent.atomic.AtomicReference<Response?>()
    cont.invokeOnCancellation {
        runCatching { response.get()?.close() }
        runCatching { cancel() }
    }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) { if (cont.isActive) cont.resumeWithException(e) }
        override fun onResponse(call: Call, r: Response) {
            response.set(r)
            if (cont.isActive) cont.resume(r) else runCatching { r.close() }
        }
    })
}

/** Reads `data:` lines of a server-sent-events body, calling [onData] for each payload. */
inline fun Response.forEachSse(onEvent: (event: String?, data: String) -> Unit) {
    val src = body!!.source()
    var event: String? = null
    val buf = StringBuilder()
    while (true) {
        val line = src.readUtf8Line() ?: break
        when {
            line.isEmpty() -> {
                if (buf.isNotEmpty()) { onEvent(event, buf.toString()); buf.clear() }
                event = null
            }
            line.startsWith("event:") -> event = line.substring(6).trim()
            line.startsWith("data:") -> { if (buf.isNotEmpty()) buf.append('\n'); buf.append(line.substring(5).trimStart()) }
        }
    }
    if (buf.isNotEmpty()) onEvent(event, buf.toString())
}

/**
 * Streaming variant for model responses. The socket read runs on an IO coroutine feeding a channel; when the
 * collecting coroutine is cancelled (the user tapped Stop), the response is closed at once, so a blocked read
 * returns immediately instead of waiting for the next token or the read timeout.
 */
suspend fun Response.forEachSseCancellable(onEvent: suspend (event: String?, data: String) -> Unit) {
    coroutineScope {
        val channel = Channel<Pair<String?, String>>(Channel.UNLIMITED)
        val reader = launch(Dispatchers.IO) {
            try {
                forEachSse { event, data ->
                    if (!isActive) throw CancellationException("Stopped")
                    channel.trySend(event to data).getOrThrow()
                }
                channel.close()
            } catch (t: Throwable) {
                channel.close(t)
                if (t is CancellationException) throw t
            }
        }
        try {
            for ((event, data) in channel) onEvent(event, data)
        } finally {
            reader.cancel()
            runCatching { close() }
        }
    }
}
