package com.minis.aiautomationhub.ui

import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import android.widget.Toast
import android.content.Context

/**
 * Foreground browser surface. Cookies and DOM storage use WebView's persistent
 * app profile; no JavaScript bridge to native app APIs is exposed.
 */
@Composable
fun BrowserScreen(context: Context, onBack: () -> Unit) {
    val colors = hubColors()
    val typography = hubTypography()
    var address by remember { mutableStateOf("https://example.com") }
    var pageTitle by remember { mutableStateOf("Браузер") }
    var pageError by remember { mutableStateOf<String?>(null) }
    var webView by remember { mutableStateOf<WebView?>(null) }

    fun navigate(raw: String) {
        val candidate = raw.trim().let {
            if (it.contains("://")) it else "https://$it"
        }
        val uri = runCatching { Uri.parse(candidate) }.getOrNull()
        if (uri == null || uri.scheme !in setOf("http", "https") ||
            uri.host.isNullOrBlank() || uri.userInfo != null
        ) {
            pageError = "Разрешены только корректные HTTP/HTTPS-адреса без встроенных логина и пароля."
            return
        }
        pageError = null
        address = uri.toString()
        webView?.loadUrl(uri.toString())
    }

    BackHandler(enabled = webView?.canGoBack() == true) {
        webView?.goBack()
    }

    DisposableEffect(Unit) {
        onDispose {
            CookieManager.getInstance().flush()
            webView?.stopLoading()
            webView?.destroy()
            webView = null
        }
    }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Назад") }
            Column(Modifier.weight(1f)) {
                Text("Браузер", style = typography.titleLarge, color = colors.onSurface)
                Text(pageTitle, style = typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                label = { Text("Адрес сайта") }
            )
            Button(onClick = { navigate(address) }) { Text("Перейти") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { webView?.takeIf { it.canGoBack() }?.goBack() }, enabled = webView?.canGoBack() == true) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Назад по истории")
            }
            IconButton(onClick = { webView?.takeIf { it.canGoForward() }?.goForward() }, enabled = webView?.canGoForward() == true) {
                Icon(Icons.Default.ArrowForward, contentDescription = "Вперёд")
            }
            IconButton(onClick = { webView?.reload() }) {
                Icon(Icons.Default.Refresh, contentDescription = "Обновить")
            }
            Text("Сессия WebView сохраняется на устройстве", style = typography.bodySmall, color = colors.onSurfaceVariant)
        }
        pageError?.let { Text(it, color = colors.error, style = typography.bodySmall) }
        AndroidView(
            modifier = Modifier.fillMaxWidth().weight(1f),
            factory = { viewContext ->
                WebView(viewContext).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    settings.safeBrowsingEnabled = true
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            val uri = request.url
                            if (uri.scheme !in setOf("http", "https") || uri.host.isNullOrBlank() || uri.userInfo != null) {
                                pageError = "Переход заблокирован: разрешены только HTTP/HTTPS-адреса."
                                return true
                            }
                            return false
                        }

                        override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                            super.onPageStarted(view, url, favicon)
                            if (!url.isNullOrBlank()) address = url
                            pageError = null
                        }

                        override fun onPageFinished(view: WebView, url: String?) {
                            super.onPageFinished(view, url)
                            pageTitle = view.title?.takeIf { it.isNotBlank() } ?: "Браузер"
                            if (!url.isNullOrBlank()) address = url
                            CookieManager.getInstance().flush()
                        }
                    }
                    webView = this
                    loadUrl("https://example.com")
                }
            }
        )
    }
}
