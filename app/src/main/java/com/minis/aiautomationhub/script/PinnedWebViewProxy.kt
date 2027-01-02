package com.minis.aiautomationhub.script

import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Per-screen local CONNECT proxy for WebView.
 *
 * WebView resolves the proxy endpoint (127.0.0.1) only. For each HTTPS CONNECT,
 * this proxy resolves the destination once, rejects the entire DNS answer if any
 * address is private/reserved, and connects the socket directly to one of the
 * already-validated InetAddress values. It never re-resolves the destination at
 * connect time. TLS remains end-to-end between WebView and the requested origin.
 *
 * Fail closed: if WebView proxy override is unsupported or installation fails,
 * the caller must not allow navigation. There is deliberately no direct fallback.
 */
/**
 * Parse a WebView HTTPS CONNECT authority. This proxy intentionally supports only
 * port 443 so it cannot be used as a general public-port scanner.
 */
internal fun isTunnelProofValid(navigationStartedAtNanos: Long, lastTunnelAtNanos: Long?, activeTunnelCount: Int): Boolean =
    (lastTunnelAtNanos != null && lastTunnelAtNanos >= navigationStartedAtNanos) || activeTunnelCount > 0

/** Bounded history prevents long-lived browser sessions accumulating one entry per host. */
internal class BoundedTunnelHistory(private val maxEntries: Int = MAX_TUNNEL_HISTORY_ENTRIES) {
    init {
        require(maxEntries > 0) { "maxEntries must be positive" }
    }

    private val entries = java.util.LinkedHashMap<String, Long>(maxEntries, 0.75f, false)

    @Synchronized
    fun record(host: String, timestampNanos: Long) {
        entries[host] = timestampNanos
        while (entries.size > maxEntries) {
            val iterator = entries.entries.iterator()
            if (iterator.hasNext()) {
                iterator.next()
                iterator.remove()
            } else {
                break
            }
        }
    }

    @Synchronized
    fun lastAt(host: String): Long? = entries[host]

    @Synchronized
    fun size(): Int = entries.size

    @Synchronized
    fun clear() = entries.clear()
}

internal const val MAX_TUNNEL_HISTORY_ENTRIES = 256

/** A failed CONNECT response write must never publish navigation proof. */
internal fun publishTunnelProofAfterConnectResponse(
    writeConnectResponse: () -> Unit,
    registerProof: () -> Unit
) {
    writeConnectResponse()
    registerProof()
}

internal fun parsePinnedProxyAuthority(authority: String): Pair<String, Int>? {
    if (authority.length > 300 || authority.any {
            it <= ' ' || it == '@' || it == '/' || it == '?' || it == '#'
        }) return null
    return try {
        val uri = URI("https://$authority")
        val host = uri.host?.removePrefix("[")?.removeSuffix("]")?.takeIf { it.isNotBlank() } ?: return null
        val port = if (uri.port == -1) 443 else uri.port
        if (port != 443 || uri.rawUserInfo != null) null else host to port
    } catch (_: Exception) {
        null
    }
}

class PinnedWebViewProxy : Closeable {
    private val closed = AtomicBoolean(false)
    private val workers = Executors.newFixedThreadPool(32) { task ->
        Thread(task, "hub-pinned-proxy-worker").apply { isDaemon = true }
    }
    private val activeClients = ConcurrentHashMap.newKeySet<Socket>()
    @Volatile private var server: ServerSocket? = null
    @Volatile private var acceptThread: Thread? = null
    @Volatile private var controller: ProxyController? = null

    @Volatile
    var localPort: Int = -1
        private set

    /** Successful HTTPS CONNECT responses actually flushed to WebView. */
    private val establishedTunnelCounter = AtomicLong(0L)
    val establishedTunnelCount: Long
        get() = establishedTunnelCounter.get()

    private val activeTunnelCounts = ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger>()
    private val tunnelHistory = BoundedTunnelHistory()

    /**
     * Proof for the current navigation: either a CONNECT was established after it began,
     * or WebView is reusing a currently active CONNECT tunnel to the same normalized host.
     * A historical tunnel alone is not sufficient proof for a later page load.
     */
    fun hasObservedTunnelFor(host: String?, navigationStartedAtNanos: Long): Boolean {
        if (host.isNullOrBlank()) return false
        val normalized = host.trim().removePrefix("[").removeSuffix("]").lowercase().trimEnd('.')
        return isTunnelProofValid(
            navigationStartedAtNanos,
            tunnelHistory.lastAt(normalized),
            activeTunnelCounts[normalized]?.get() ?: 0
        )
    }

    suspend fun install() {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            throw IllegalStateException("WebView proxy override is not supported")
        }
        val listener = ServerSocket()
        listener.reuseAddress = false
        listener.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 32)
        server = listener
        localPort = listener.localPort
        acceptThread = Thread({
            while (!closed.get()) {
                try {
                    val client = listener.accept()
                    if (activeClients.size >= 12) {
                        client.close()
                        continue
                    }
                    client.soTimeout = 10_000
                    activeClients.add(client)
                    workers.execute { handle(client) }
                } catch (_: Exception) {
                    if (!closed.get()) close()
                }
            }
        }, "hub-pinned-proxy-accept").apply { isDaemon = true; start() }

        try {
            val proxy = ProxyController.getInstance()
            controller = proxy
            suspendCancellableCoroutine<Unit> { continuation ->
                try {
                    proxy.setProxyOverride(
                        ProxyConfig.Builder().addProxyRule("127.0.0.1:$localPort").build(),
                        Executor { command -> command.run() },
                        Runnable {
                            if (continuation.isActive) {
                                continuation.resume(Unit)
                            } else {
                                // Cancellation can race the asynchronous override operation.
                                // Clear again after the set callback so a late install cannot
                                // leave WebView pointing at a closed local proxy.
                                runCatching {
                                    proxy.clearProxyOverride(
                                        Executor { command -> command.run() },
                                        Runnable {}
                                    )
                                }
                            }
                        }
                    )
                } catch (error: Exception) {
                    if (continuation.isActive) continuation.resumeWithException(error)
                }
                continuation.invokeOnCancellation { close() }
            }
        } catch (error: Exception) {
            close()
            throw error
        }
    }

    private fun handle(client: Socket) {
        try {
            client.use { socket ->
                val header = readHeaderBlock(socket.getInputStream()) ?: return
                val requestLine = header.lineSequence().firstOrNull().orEmpty()
                val parts = requestLine.split(' ')
                if (parts.size != 3 || parts[0] != "CONNECT" || parts[2] != "HTTP/1.1") {
                    writeResponse(socket, 405, "CONNECT required")
                    return
                }

                val target = parsePinnedProxyAuthority(parts[1])
                if (target == null) {
                    writeResponse(socket, 403, "HTTPS CONNECT target rejected")
                    return
                }
                val check = UrlGuard.checkSyntax("https://${formatHost(target.first)}:${target.second}/")
                if (!check.valid || check.host == null) {
                    writeResponse(socket, 403, "Destination rejected")
                    return
                }

                // Use the normalized authority host, not URI.host from UrlGuard,
                // because some Android/JDK implementations retain brackets on IPv6 hosts.
                val destinationHost = target.first.lowercase()
                val addresses = try {
                    InetAddress.getAllByName(destinationHost).toList()
                } catch (_: Exception) {
                    writeResponse(socket, 502, "Destination unavailable")
                    return
                }
                if (UrlGuard.checkResolvedAddresses(destinationHost, addresses) != null) {
                    writeResponse(socket, 403, "Destination address rejected")
                    return
                }

                // Connect to the exact validated address object: no second DNS lookup.
                var upstream: Socket? = null
                for (address in addresses) {
                    try {
                        upstream = Socket()
                        upstream.connect(InetSocketAddress(address, target.second), 5_000)
                        upstream.soTimeout = 0
                        break
                    } catch (_: Exception) {
                        runCatching { upstream?.close() }
                        upstream = null
                    }
                }
                val remote = upstream ?: run {
                    writeResponse(socket, 502, "Destination unavailable")
                    return
                }
                remote.use {
                    socket.soTimeout = 0
                    val normalizedHost = destinationHost.trimEnd('.')
                    var proofRegistered = false
                    try {
                        // Do not publish tunnel proof until the successful CONNECT response
                        // has actually been written and flushed to the WebView socket. Before
                        // this point a failed client write must not satisfy navigation gating.
                        publishTunnelProofAfterConnectResponse(
                            writeConnectResponse = {
                                val output = BufferedOutputStream(socket.getOutputStream())
                                output.write("HTTP/1.1 200 Connection Established\r\nProxy-Agent: AI-Automation-Hub\r\n\r\n".toByteArray(StandardCharsets.US_ASCII))
                                output.flush()
                            },
                            registerProof = {
                                activeTunnelCounts.computeIfAbsent(normalizedHost) {
                                    java.util.concurrent.atomic.AtomicInteger()
                                }.incrementAndGet()
                                proofRegistered = true
                                tunnelHistory.record(normalizedHost, System.nanoTime())
                                establishedTunnelCounter.incrementAndGet()
                            }
                        )
                        val clientToServer = workers.submit {
                            try {
                                copyStream(socket.getInputStream(), remote.getOutputStream())
                            } finally {
                                runCatching { remote.shutdownOutput() }
                            }
                        }
                        try {
                            copyStream(remote.getInputStream(), socket.getOutputStream())
                        } finally {
                            runCatching { socket.shutdownOutput() }
                            runCatching { socket.close() }
                            clientToServer.cancel(true)
                        }
                    } finally {
                        if (proofRegistered) {
                            activeTunnelCounts.computeIfPresent(normalizedHost) { _, count ->
                                if (count.decrementAndGet() <= 0) null else count
                            }
                        }
                    }
                }
            }
        } finally {
            activeClients.remove(client)
            runCatching { client.close() }
        }
    }

    private fun formatHost(host: String): String =
        if (host.contains(':') && !host.startsWith("[")) "[$host]" else host

    private fun readHeaderBlock(input: InputStream): String? {
        val bytes = ArrayList<Byte>(1024)
        var matched = 0
        val terminator = byteArrayOf(13, 10, 13, 10)
        while (bytes.size < 16_384) {
            val next = input.read()
            if (next < 0) return null
            bytes.add(next.toByte())
            matched = when {
                next.toByte() == terminator[matched] -> matched + 1
                next.toByte() == terminator[0] -> 1
                else -> 0
            }
            if (matched == terminator.size) {
                return String(bytes.toByteArray(), StandardCharsets.US_ASCII)
            }
        }
        return null
    }

    private fun copyStream(input: InputStream, output: java.io.OutputStream) {
        val buffer = ByteArray(16 * 1024)
        try {
            while (!closed.get()) {
                val count = input.read(buffer)
                if (count < 0) break
                output.write(buffer, 0, count)
                output.flush()
            }
        } catch (_: Exception) {
            // Socket closure is the normal tunnel termination path.
        }
    }

    private fun writeResponse(socket: Socket, status: Int, message: String) {
        runCatching {
            socket.getOutputStream().write(
                "HTTP/1.1 $status $message\r\nConnection: close\r\nContent-Length: 0\r\n\r\n"
                    .toByteArray(StandardCharsets.US_ASCII)
            )
            socket.getOutputStream().flush()
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching {
            controller?.clearProxyOverride(Executor { command -> command.run() }, Runnable {})
        }
        runCatching { server?.close() }
        activeClients.toList().forEach { runCatching { it.close() } }
        activeClients.clear()
        tunnelHistory.clear()
        runCatching { workers.shutdownNow() }
        controller = null
        server = null
        localPort = -1
    }
}
