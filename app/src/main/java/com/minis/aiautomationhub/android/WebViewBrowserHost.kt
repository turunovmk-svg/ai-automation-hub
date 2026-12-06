package com.minis.aiautomationhub.android

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.webkit.WebView
import android.webkit.WebResourceResponse
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream
import java.net.InetAddress
import com.minis.aiautomationhub.script.BrowserHost
import com.minis.aiautomationhub.script.BrowserSession
import com.minis.aiautomationhub.script.HostResult
import com.minis.aiautomationhub.script.UrlGuard
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Локальный браузерный executor на Android WebView.
 *
 * WebView создаётся на отдельном потоке с Looper (требование WebView),
 * все вызовы синхронизируются через Handler. TLS-проверка НЕ отключается,
 * file:// и произвольные схемы блокируются UrlGuard на уровне шагов.
 *
 * Работает в foreground и в Worker (фон) в пределах ограничений Android:
 * WebView в фоне может быть приостановлен системой — это документируется.
 */
class WebViewBrowserHost(private val context: Context) : BrowserHost {

    override fun openSession(): BrowserSession? {
        return try {
            WebViewBrowserSession(context.applicationContext)
        } catch (e: Exception) {
            null
        }
    }
}

class WebViewBrowserSession(private val appContext: Context) : BrowserSession {

    private val thread = HandlerThread("webview-browser").apply { start() }
    private val handler = Handler(thread.looper)
    @Volatile private var webView: WebView? = null
    @Volatile private var destroyed = false

    private fun <T> call(timeoutMs: Long, block: () -> T): T? {
        val latch = CountDownLatch(1)
        val result = arrayOfNulls<Any>(1)
        handler.post {
            try {
                result[0] = block()
            } catch (e: Exception) {
                result[0] = e
            } finally {
                latch.countDown()
            }
        }
        latch.await(timeoutMs + 5_000, TimeUnit.MILLISECONDS)
        @Suppress("UNCHECKED_CAST")
        val r = result[0]
        if (r is Exception) throw r
        @Suppress("UNCHECKED_CAST")
        return r as T?
    }

    override fun open(url: String, timeoutMs: Long): HostResult {
        if (destroyed) return HostResult(false, "Browser session already closed")
        val initialCheck = checkNetworkTarget(url)
        if (initialCheck != null) return HostResult(false, initialCheck)
        val loadLatch = CountDownLatch(1)
        val loadError = AtomicReference<String?>(null)
        return try {
            // Create and start WebView on its Looper thread, but never wait for
            // page callbacks from that same thread: doing so deadlocks WebView.
            val started = call(5_000) {
                val wv = WebView(appContext)
                webView = wv
                wv.settings.javaScriptEnabled = true
                wv.settings.domStorageEnabled = true
                // TLS verification remains enabled; URL schemes are validated by the step executor.
                wv.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: android.webkit.WebResourceRequest?
                    ): Boolean {
                        val target = request?.url?.toString() ?: return true
                        val error = checkNetworkTarget(target)
                        if (error != null) {
                            loadError.set(error)
                            loadLatch.countDown()
                            return true
                        }
                        return false
                    }

                    // Apply the same URL and resolved-address policy to subresources
                    // (scripts, images, frames, XHR/fetch where WebView interception applies),
                    // not only top-level navigations.
                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: android.webkit.WebResourceRequest?
                    ): WebResourceResponse? {
                        val target = request?.url?.toString() ?: return blockedResponse()
                        return if (checkNetworkTarget(target) != null) blockedResponse() else null
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        loadLatch.countDown()
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: android.webkit.WebResourceRequest?,
                        error: android.webkit.WebResourceError?
                    ) {
                        if (request?.isForMainFrame == true) {
                            loadError.set(error?.description?.toString())
                            loadLatch.countDown()
                        }
                    }
                }
                wv.loadUrl(url)
                true
            } ?: false
            if (!started) {
                HostResult(false, "Browser initialization timed out")
            } else {
                // Wait on the caller thread, leaving the WebView Looper free to
                // deliver onPageFinished/onReceivedError callbacks.
                val ok = loadLatch.await(timeoutMs, TimeUnit.MILLISECONDS)
                if (!ok) {
                    HostResult(false, "Page load timed out after ${timeoutMs}ms")
                } else {
                    val error = loadError.get()
                    if (error != null) HostResult(false, "Page load error: $error")
                    else HostResult(true, "Page loaded")
                }
            }
        } catch (e: Exception) {
            HostResult(false, "Browser open failed: ${e.message}")
        }
    }

    /**
     * Defense-in-depth check for every URL WebView is about to load. Unlike HttpEngine,
     * WebView does not expose a supported per-request DNS pinning hook, so this reduces
     * SSRF exposure but cannot fully eliminate DNS-rebinding TOCTOU risk.
     */
    private fun checkNetworkTarget(url: String): String? {
        val syntax = UrlGuard.checkSyntax(url)
        if (!syntax.valid) return syntax.error ?: "Navigation blocked by URL policy"
        val host = syntax.host ?: return "URL host is missing"
        val addresses = try {
            InetAddress.getAllByName(host).toList()
        } catch (_: Exception) {
            return "Browser target host could not be resolved"
        }
        return UrlGuard.checkResolvedAddresses(host, addresses)
    }

    private fun blockedResponse(): WebResourceResponse =
        WebResourceResponse(
            "text/plain",
            "UTF-8",
            403,
            "Blocked by URL policy",
            mapOf("Cache-Control" to "no-store"),
            ByteArrayInputStream("Blocked by URL policy".toByteArray(Charsets.UTF_8))
        )

    override fun eval(js: String, timeoutMs: Long): String? {
        if (destroyed) return null
        return try {
            val result = arrayOfNulls<String>(1)
            val resultLatch = CountDownLatch(1)
            // Schedule JavaScript evaluation on the WebView Looper, but wait
            // for its callback on the caller thread. Waiting inside call()
            // would block the Looper that must deliver this callback.
            val scheduled = call(5_000) {
                val wv = webView ?: return@call false
                wv.evaluateJavascript(js) { value ->
                    var v = value
                    if (v != null && v.startsWith("\"") && v.endsWith("\"")) {
                        v = v.substring(1, v.length - 1)
                            .replace("\\\"", "\"").replace("\\\\", "\\").replace("\\n", "\n")
                    }
                    if (v == "null") v = null
                    result[0] = v
                    resultLatch.countDown()
                }
                true
            } ?: false
            if (!scheduled) return null
            if (!resultLatch.await(timeoutMs, TimeUnit.MILLISECONDS)) return null
            result[0]
        } catch (e: Exception) {
            null
        }
    }

    override fun close() {
        if (destroyed) return
        destroyed = true
        handler.post {
            try {
                webView?.destroy()
            } catch (_: Exception) {
            }
            webView = null
        }
        thread.quitSafely()
    }
}
