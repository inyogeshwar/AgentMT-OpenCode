package com.inyogeshwar.agentmt.agent.llm

import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * SSRF-hardened HTTP client for tools that fetch caller/LLM-supplied URLs
 * (e.g. web_fetch). Defence in depth:
 *   1. scheme + host allow-list (http/https only, host must be non-blank)
 *   2. DNS resolution pinned to a public-only resolver — private / loopback /
 *      link-local / metadata / multicast / unspecified addresses are rejected
 *      *before* any connection is opened (defeats DNS rebinding to localhost)
 *   3. a redirect interceptor that re-validates every hop's host + resolved IPs
 *   4. redirects disabled at the client level and handled manually via the
 *      interceptor, so no hop can bypass validation
 *
 * This is deliberately stricter than the general-purpose [Http.client] used for
 * LLM provider calls (which may legitimately target localhost/LM Studio).
 */
object SafeFetch {
    private val PUBLIC_DNS = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val all = Dns.SYSTEM.lookup(hostname)
            if (all.isEmpty()) throw UnsafeUrl("Could not resolve host: $hostname")
            val bad = all.firstOrNull { !isPublic(it) }
            if (bad != null) throw UnsafeUrl("Host resolves to a non-public address ($bad)")
            return all
        }
    }

    class UnsafeUrl(message: String) : IllegalArgumentException(message)

    /** True only for globally-routable addresses. */
    private fun isPublic(ip: InetAddress): Boolean {
        if (ip.isLoopbackAddress || ip.isLinkLocalAddress || ip.isMulticastAddress ||
            ip.isAnyLocalAddress || ip.isSiteLocalAddress) return false
        val bytes = ip.address
        if (bytes.size == 4) {
            val a = bytes[0].toInt() and 0xff
            val b = bytes[1].toInt() and 0xff
            // 0.0.0.0/8, 10/8, 100.64/10 (CGNAT), 127/8, 169.254/16, 172.16/12,
            // 192.0.0/24, 192.168/16, 198.18/15 (benchmark), 224/4, 240/4
            if (a == 0 || a == 10 || a == 127 || a == 169 && b == 254 ||
                a == 172 && b in 16..31 || a == 192 && (b == 168 || b == 0) ||
                a == 100 && b in 64..127 || a == 198 && (b == 18 || b == 19) ||
                a >= 224) return false
            // AWS/GCP/Azure metadata endpoints
            if (a == 169 && b == 254) return false
        } else if (ip is Inet6Address) {
            if (ip.isIPv4CompatibleAddress) return false
            val b = bytes
            // ::1 handled by isLoopbackAddress; fc00::/7 (ULA), fe80::/10 (link-local),
            // ff00::/8 (multicast), :: and ::ffff:0:0/96 mapped handled above
            if ((b[0].toInt() and 0xfe) == 0xfc) return false
            if ((b[0].toInt() and 0xff) == 0xfe && (b[1].toInt() and 0xc0) == 0x80) return false
            if ((b[0].toInt() and 0xff) == 0xff) return false
            if (b.all { it == 0.toByte() }) return false
        }
        return true
    }

    /** Validate scheme + host and resolve IPs before any network access. */
    fun validate(rawUrl: String): String {
        val url = rawUrl.trim()
        val uri = runCatching { URI.create(url) }.getOrElse { throw UnsafeUrl("Malformed URL") }
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") throw UnsafeUrl("Only http(s) URLs are allowed.")
        val host = uri.host ?: throw UnsafeUrl("URL has no host.")
        if (host.isBlank()) throw UnsafeUrl("URL has no host.")
        if (host.equals("localhost", true) || host.endsWith(".localhost", true) ||
            host.equals("metadata.google.internal", true)) throw UnsafeUrl("Host is not allowed.")
        // Numeric literals: validate directly (DNS resolver also catches these).
        val literal = runCatching { InetAddress.getByName(host) }.getOrNull()
        if (literal != null && !isPublic(literal)) throw UnsafeUrl("Host resolves to a non-public address.")
        // Force DNS resolution now so rebinding to a private IP after validation fails at connect time.
        PUBLIC_DNS.lookup(host)
        return url
    }

    val client: OkHttpClient = OkHttpClient.Builder()
        .dns(PUBLIC_DNS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor(RedirectGuard())
        .build()

    /** Manually follows redirects, re-validating every hop. */
    private class RedirectGuard : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            var request = chain.request()
            var redirects = 0
            while (true) {
                val response = chain.proceed(request)
                val location = response.header("Location") ?: return response
                if (response.code !in 300..399) return response
                if (++redirects > 5) {
                    response.close()
                    throw UnsafeUrl("Too many redirects")
                }
                val next = runCatching { URI.create(location) }.getOrNull()
                val resolved = when {
                    next?.isAbsolute == true -> next.toString()
                    next?.host == null -> request.url.resolve(location)?.toString()
                    else -> location
                } ?: run { response.close(); throw UnsafeUrl("Invalid redirect") }
                validate(resolved)
                response.close()
                request = Request.Builder().url(resolved).headers(request.headers).build()
            }
        }
    }
}
