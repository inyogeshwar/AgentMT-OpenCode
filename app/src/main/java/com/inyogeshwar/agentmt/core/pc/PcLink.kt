package com.inyogeshwar.agentmt.core.pc

import android.content.Context
import com.inyogeshwar.agentmt.data.secure.SecretVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * Talks to the AgentMT PC companion (pc/agentmt-pc.mjs) on the LAN (D-050). Paired PCs are kept in private prefs;
 * each PC's bearer token lives encrypted in the Keystore-backed [SecretVault] as "pc:<id>".
 */
class PcLink(context: Context, private val vault: SecretVault) {
    data class Pc(
        val id: String,
        val name: String,
        val host: String,
        val port: Int,
        val hostname: String = "",
        val os: String = "",
        /** SHA-256 hex fingerprint pinned at pairing for TLS; empty only for legacy/explicit HTTP pairings. */
        val tlsFingerprint: String = "",
        /** Device ID returned by companion when HMAC-SHA256 request signing is enabled. */
        val deviceId: String = "",
        val hasHmac: Boolean = false,
    ) {
        val address get() = "$host:$port"
        val isEncrypted get() = tlsFingerprint.isNotBlank()
        val base get() = if (isEncrypted) "https://$host:$port" else "http://$host:$port"
    }
    data class Found(val name: String, val host: String, val port: Int)
    data class ExecResult(val exitCode: Int, val stdout: String, val stderr: String, val timedOut: Boolean)
    class PcError(message: String) : Exception(message)

    private val prefs = context.getSharedPreferences("pc_link", Context.MODE_PRIVATE)
    private val _pcs = MutableStateFlow(readPcs())
    val pcs: StateFlow<List<Pc>> = _pcs
    private val _enabled = MutableStateFlow(prefs.getBoolean("enabled", false))
    val enabled: StateFlow<Boolean> = _enabled
    private val _activeId = MutableStateFlow(prefs.getString("active", null))
    val activeId: StateFlow<String?> = _activeId

    private val client = OkHttpClient.Builder().connectTimeout(4, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS).build()
    private val json = "application/json; charset=utf-8".toMediaType()

    /** The PC commands run on, or null for "This phone". */
    val active: Pc? get() = if (!_enabled.value) null else _pcs.value.firstOrNull { it.id == _activeId.value }

    fun setEnabled(on: Boolean) { prefs.edit().putBoolean("enabled", on).apply(); _enabled.value = on }
    fun use(id: String?) { prefs.edit().putString("active", id).apply(); _activeId.value = id; if (id != null) setEnabled(true) }
    fun rename(id: String, name: String) = save(_pcs.value.map { if (it.id == id) it.copy(name = name.trim().ifEmpty { it.name }) else it })
    fun remove(id: String) {
        vault.remove("pc:$id"); vault.remove("pc:$id:hmac"); save(_pcs.value.filterNot { it.id == id })
        if (_activeId.value == id) use(null)
    }

    private fun readPcs(): List<Pc> = runCatching {
        val a = JSONArray(prefs.getString("pcs", "[]"))
        (0 until a.length()).map { i -> a.getJSONObject(i).let { o ->
            Pc(
                o.getString("id"),
                o.optString("name"),
                o.getString("host"),
                o.optInt("port", DEFAULT_PORT),
                o.optString("hostname"),
                o.optString("os"),
                normalizeFingerprint(o.optString("tlsFingerprint")),
                o.optString("deviceId"),
                o.optBoolean("hasHmac", false),
            )
        } }
    }.getOrDefault(emptyList())

    private fun save(list: List<Pc>) {
        val a = JSONArray()
        list.forEach {
            a.put(
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .put("host", it.host)
                    .put("port", it.port)
                    .put("hostname", it.hostname)
                    .put("os", it.os)
                    .put("tlsFingerprint", it.tlsFingerprint)
                    .put("deviceId", it.deviceId)
                    .put("hasHmac", it.hasHmac),
            )
        }
        prefs.edit().putString("pcs", a.toString()).apply(); _pcs.value = list
    }

    // ---------- discovery ----------
    /** Broadcasts AGENTMT_DISCOVER on UDP 1251 and collects "AGENTMT_PC <name> <port>" replies for [timeoutMs]. */
    suspend fun discover(timeoutMs: Int = 2000): List<Found> = withContext(Dispatchers.IO) {
        val found = LinkedHashMap<String, Found>()
        DatagramSocket().use { s ->
            s.broadcast = true
            s.soTimeout = 250
            val msg = DISCOVER.toByteArray()
            broadcastAddresses().forEach { addr -> runCatching { s.send(DatagramPacket(msg, msg.size, addr, DISCOVERY_PORT)) } }
            val deadline = System.currentTimeMillis() + timeoutMs
            val buf = ByteArray(512)
            while (System.currentTimeMillis() < deadline) {
                val p = DatagramPacket(buf, buf.size)
                try { s.receive(p) } catch (_: SocketTimeoutException) { continue }
                parseReply(String(p.data, 0, p.length, Charsets.UTF_8), p.address.hostAddress ?: continue)?.let { found[it.host + ":" + it.port] = it }
            }
        }
        found.values.toList()
    }

    private fun broadcastAddresses(): List<InetAddress> {
        val out = linkedSetOf<InetAddress>(InetAddress.getByName("255.255.255.255"))
        runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().filter { it.isUp && !it.isLoopback }
                .flatMap { it.interfaceAddresses }.mapNotNull { it.broadcast }.forEach { out += it }
        }
        return out.toList()
    }

    private fun clientFor(pc: Pc, readTimeoutSec: Long = 30, callTimeoutMs: Long? = null): OkHttpClient {
        val fp = normalizeFingerprint(pc.tlsFingerprint)
        val b = client.newBuilder().readTimeout(readTimeoutSec, TimeUnit.SECONDS)
        if (callTimeoutMs != null) b.callTimeout(callTimeoutMs, TimeUnit.MILLISECONDS)
        if (fp.isNotEmpty()) {
            val tm = pinnedTrustManager(fp)
            val ssl = SSLContext.getInstance("TLS").apply { init(null, arrayOf(tm), SecureRandom()) }
            b.sslSocketFactory(ssl.socketFactory, tm)
            // Safe because the exact leaf certificate SHA-256 fingerprint is pinned above.
            b.hostnameVerifier { _, _ -> true }
        }
        return b.build()
    }

    // ---------- pairing ----------
    /**
     * Pairs with [host]:[port]. Uses HTTPS with certificate pinning by default (Option B).
     * When [allowHttp] is explicitly enabled (e.g. PC lacks openssl and runs --insecure-http), pairs over HTTP
     * and relies on HMAC-SHA256 signed requests (Option A).
     */
    suspend fun pair(host: String, port: Int, code: String, deviceName: String, allowHttp: Boolean = false): Pc = withContext(Dispatchers.IO) {
        val h = host.trim()
        val fp: String
        val nonceRes: JSONObject
        val pairClient: OkHttpClient
        val base: String
        if (!allowHttp) {
            base = "https://$h:$port"
            val captured = AtomicReference<String?>(null)
            val tofuTm = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
                override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                    val leaf = chain.firstOrNull() ?: throw CertificateException("No server certificate")
                    captured.set(certFingerprint(leaf))
                }
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
            val tofuSsl = SSLContext.getInstance("TLS").apply { init(null, arrayOf(tofuTm), SecureRandom()) }
            val tofuClient = client.newBuilder().sslSocketFactory(tofuSsl.socketFactory, tofuTm).hostnameVerifier { _, _ -> true }.build()
            nonceRes = try {
                call(Request.Builder().url("$base/pair/nonce").build(), tofuClient)
            } catch (e: Exception) {
                throw PcError("Could not establish HTTPS with $h:$port. Update pc/agentmt-pc.mjs (or enable \"Allow HTTP\" if PC has no openssl). Details: ${e.message ?: e.javaClass.simpleName}")
            }
            fp = captured.get()?.let(::normalizeFingerprint).orEmpty()
            if (fp.length != 64) throw PcError("PC did not present a valid TLS certificate.")
            val advertisedFp = normalizeFingerprint(nonceRes.optString("tlsFingerprint"))
            if (advertisedFp.isNotEmpty() && !MessageDigest.isEqual(advertisedFp.toByteArray(), fp.toByteArray())) {
                throw PcError("TLS certificate fingerprint mismatch during pairing.")
            }
            pairClient = clientFor(Pc("tmp", h, h, port, tlsFingerprint = fp))
        } else {
            base = "http://$h:$port"
            fp = ""
            nonceRes = call(Request.Builder().url("$base/pair/nonce").build(), client)
            pairClient = client
        }
        val nonce = nonceRes.getString("nonce")
        val existing = _pcs.value.firstOrNull { it.host == h && it.port == port }
        val body = JSONObject().put("deviceName", deviceName).put("nonce", nonce).put("proof", proof(code.filter { it.isDigit() }, nonce))
        val r = call(Request.Builder().url("$base/pair").post(body.toString().toRequestBody(json)).build(), pairClient)
        val token = r.getString("token")
        val deviceId = r.optString("deviceId")
        val hmacKey = r.optString("hmacKey")
        val useHmac = deviceId.isNotBlank() && hmacKey.isNotBlank()
        if (allowHttp && !useHmac) {
            throw PcError("Update pc/agentmt-pc.mjs on your PC to enable HMAC-SHA256 signing for HTTP pairing.")
        }
        val pc = Pc(
            id = existing?.id ?: UUID.randomUUID().toString(),
            name = r.optString("name").ifBlank { h },
            host = h,
            port = port,
            hostname = r.optString("hostname"),
            os = r.optString("os"),
            tlsFingerprint = fp,
            deviceId = deviceId,
            hasHmac = useHmac,
        )
        vault.put("pc:${pc.id}", token)
        if (useHmac) vault.put("pc:${pc.id}:hmac", hmacKey) else vault.remove("pc:${pc.id}:hmac")
        save(_pcs.value.filterNot { it.id == pc.id } + pc)
        pc
    }

    // ---------- calls ----------
    private fun authed(pc: Pc, method: String, pathWithQuery: String, bodyBytes: ByteArray? = null): Request.Builder {
        val builder = Request.Builder().url(pc.base + pathWithQuery)
        val bytes = bodyBytes ?: ByteArray(0)
        if (pc.hasHmac && pc.deviceId.isNotBlank()) {
            val hmacKey = vault.get("pc:${pc.id}:hmac") ?: throw PcError("No HMAC key for ${pc.name}; pair it again")
            val ts = (System.currentTimeMillis() / 1000L).toString()
            val nonce = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
            val sig = signRequest(hmacKey, method, pathWithQuery, ts, nonce, bytes)
            builder
                .header("X-AMT-Device", pc.deviceId)
                .header("X-AMT-Ts", ts)
                .header("X-AMT-Nonce", nonce)
                .header("X-AMT-Sig", sig)
        } else {
            val token = vault.get("pc:${pc.id}") ?: throw PcError("No token for ${pc.name}; pair it again")
            builder.header("Authorization", "Bearer $token")
        }
        if (method == "POST") builder.post(bytes.toRequestBody(json))
        return builder
    }

    private fun call(req: Request, c: OkHttpClient = client): JSONObject = c.newCall(req).execute().use { r ->
        val text = r.body?.string().orEmpty()
        val o = runCatching { JSONObject(text) }.getOrNull()
        if (!r.isSuccessful) throw PcError(o?.optString("error")?.ifBlank { null } ?: "HTTP ${r.code}")
        o ?: throw PcError("Not an AgentMT PC (bad response)")
    }

    suspend fun info(pc: Pc, timeoutMs: Long = 2500): JSONObject = withContext(Dispatchers.IO) {
        call(authed(pc, "GET", "/info").build(), clientFor(pc, callTimeoutMs = timeoutMs))
    }

    suspend fun reachable(pc: Pc): Boolean = runCatching { info(pc) }.isSuccess

    suspend fun exec(pc: Pc, cmd: String, cwd: String?, timeoutSec: Int): ExecResult = withContext(Dispatchers.IO) {
        val body = JSONObject().put("cmd", cmd).put("timeoutSec", timeoutSec).apply { if (!cwd.isNullOrBlank()) put("cwd", cwd) }.toString().toByteArray(Charsets.UTF_8)
        val o = call(authed(pc, "POST", "/exec", body).build(), clientFor(pc, readTimeoutSec = timeoutSec + 20L))
        ExecResult(o.optInt("exitCode", -1), o.optString("stdout"), o.optString("stderr"), o.optBoolean("timedOut"))
    }

    suspend fun list(pc: Pc, path: String): JSONObject = withContext(Dispatchers.IO) {
        call(authed(pc, "GET", "/fs/list?path=" + enc(path)).build(), clientFor(pc))
    }

    suspend fun read(pc: Pc, path: String): ByteArray = withContext(Dispatchers.IO) {
        val o = call(authed(pc, "GET", "/fs/read?path=" + enc(path)).build(), clientFor(pc))
        java.util.Base64.getDecoder().decode(o.optString("contentBase64"))
    }

    suspend fun write(pc: Pc, path: String, data: ByteArray): JSONObject = withContext(Dispatchers.IO) {
        val body = JSONObject().put("path", path).put("contentBase64", java.util.Base64.getEncoder().encodeToString(data)).toString().toByteArray(Charsets.UTF_8)
        call(authed(pc, "POST", "/fs/write", body).build(), clientFor(pc))
    }

    suspend fun mkdir(pc: Pc, path: String): JSONObject = withContext(Dispatchers.IO) {
        val body = JSONObject().put("path", path).toString().toByteArray(Charsets.UTF_8)
        call(authed(pc, "POST", "/fs/mkdir", body).build(), clientFor(pc))
    }

    suspend fun delete(pc: Pc, path: String, recursive: Boolean): JSONObject = withContext(Dispatchers.IO) {
        val body = JSONObject().put("path", path).put("recursive", recursive).toString().toByteArray(Charsets.UTF_8)
        call(authed(pc, "POST", "/fs/delete", body).build(), clientFor(pc))
    }

    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")

    /** Refreshes hostname/os of [pc] from /info. */
    suspend fun refreshInfo(pc: Pc): Pc? = runCatching { info(pc) }.getOrNull()?.let { o ->
        pc.copy(hostname = o.optString("hostname", pc.hostname), os = o.optString("os", pc.os)).also { n ->
            save(_pcs.value.map { if (it.id == pc.id) n else it })
        }
    }

    companion object {
        const val DEFAULT_PORT = 1250
        const val DISCOVERY_PORT = 1251
        const val DISCOVER = "AGENTMT_DISCOVER"

        fun normalizeFingerprint(raw: String?): String =
            raw.orEmpty().replace(":", "").trim().lowercase()

        fun certFingerprint(cert: X509Certificate): String =
            MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString("") { "%02x".format(it) }

        fun pinnedTrustManager(expectedFingerprint: String): X509TrustManager {
            val expected = normalizeFingerprint(expectedFingerprint)
            return object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
                override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                    val leaf = chain.firstOrNull() ?: throw CertificateException("No server certificate")
                    val actual = certFingerprint(leaf)
                    if (!MessageDigest.isEqual(expected.toByteArray(), actual.toByteArray())) {
                        throw CertificateException("PC certificate fingerprint mismatch. Re-pair if the PC certificate changed.")
                    }
                }
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
        }

        /** hex(HMAC-SHA256(key = hmacKey, msg = METHOD\nPATH\nTS\nNONCE\nSHA256(body))), identical to signRequest() in agentmt-pc.mjs. */
        fun signRequest(hmacKey: String, method: String, pathWithQuery: String, ts: String, nonce: String, body: ByteArray): String {
            val bodyHash = MessageDigest.getInstance("SHA-256").digest(body).joinToString("") { "%02x".format(it) }
            val msg = "${method.uppercase()}\n$pathWithQuery\n$ts\n$nonce\n$bodyHash"
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(hmacKey.toByteArray(Charsets.UTF_8), "HmacSHA256"))
            return mac.doFinal(msg.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
        }

        /** hex(HMAC-SHA256(key = code, message = nonce)), identical to pairingProof() in agentmt-pc.mjs. */
        fun proof(code: String, nonce: String): String {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(code.toByteArray(Charsets.UTF_8), "HmacSHA256"))
            return mac.doFinal(nonce.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
        }

        /** "AGENTMT_PC <name> <port>" → Found; the name may not contain spaces (the companion replaces them). */
        fun parseReply(text: String, host: String): Found? {
            val parts = text.trim().split(Regex("\\s+"))
            if (parts.size < 3 || parts[0] != "AGENTMT_PC") return null
            val port = parts.last().toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            return Found(parts.subList(1, parts.size - 1).joinToString(" "), host, port)
        }

        /** "192.168.1.5", "192.168.1.5:1250" or "http://host:port" → host to port. */
        fun parseAddress(input: String): Pair<String, Int>? {
            val s = input.trim().removePrefix("http://").removePrefix("https://").trimEnd('/')
            if (s.isEmpty()) return null
            val host = s.substringBeforeLast(':', s).trim()
            val port = if (s.contains(':')) s.substringAfterLast(':').toIntOrNull() ?: return null else DEFAULT_PORT
            if (host.isEmpty() || port !in 1..65535 || host.any { it.isWhitespace() || it == '/' }) return null
            return host to port
        }
    }
}

/** Lets tools reach the app's PcLink without constructor plumbing (set by AppContainer). */
object PcHub {
    @Volatile var link: PcLink? = null
    val active: PcLink.Pc? get() = link?.active
}
