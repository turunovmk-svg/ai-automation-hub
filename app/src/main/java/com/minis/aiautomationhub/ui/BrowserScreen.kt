package com.minis.aiautomationhub.ui

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.net.URI

/**
 * User-controlled authenticated WebView. It deliberately exposes no JavaScript bridge:
 * page content is read-only and no site script can call native app APIs.
 * This is the first browser foundation; workflow-step execution is not wired yet.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen() {
    val context = LocalContext.current
    val colors = hubColors()
    val typography = hubTypography()
    var address by remember { mutableStateOf("https://example.com") }
    var currentUrl by remember { mutableStateOf("") }
    var pageTitle by remember { mutableStateOf("Готов к переходу") }
    var pageText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var showClearConfirmation by remember { mutableStateOf(false) }
    var pendingAction by remember { mutableStateOf<String?>(null) }
    var selector by remember { mutableStateOf("") }
    var fillValue by remember { mutableStateOf("") }
    var actionResult by remember { mutableStateOf<String?>(null) }

    val browser = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.allowFileAccessFromFileURLs = false
            settings.allowUniversalAccessFromFileURLs = false
            settings.javaScriptCanOpenWindowsAutomatically = false
            settings.setSupportMultipleWindows(false)
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                settings.safeBrowsingEnabled = true
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val scheme = request.url.scheme?.lowercase()
                    return scheme != "http" && scheme != "https"
                }

                override fun onPageFinished(view: WebView, url: String) {
                    currentUrl = url
                    address = url
                    pageTitle = view.title?.takeIf { it.isNotBlank() } ?: url
                    error = null
                }
            }
        }
    }
    DisposableEffect(browser) {
        onDispose {
            browser.stopLoading()
            browser.webViewClient = WebViewClient()
            browser.destroy()
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
    ) {
        commonStatusBar()
        commonSheet {
            commonMarginalia("ЛИСТ 015 · BROWSER MANAGER · USER SESSION")
            commonMasthead(
                title = "Browser Manager",
                subtitle = "АВТОРИЗОВАННАЯ СЕССИЯ · РУЧНОЙ КОНТРОЛЬ"
            )
            Text(
                "Войди на сайт вручную. Браузер сохраняет WebView-сессию; автоматическое выполнение действий из сценариев пока не подключено.",
                style = typography.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextField(
                    value = address,
                    onValueChange = { address = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text("Адрес сайта") }
                )
                Button(
                    onClick = {
                        val entered = address.trim().let {
                            if (it.startsWith("http://", true) || it.startsWith("https://", true)) it else "https://$it"
                        }
                        val uri = try { URI(entered) } catch (_: Exception) { null }
                        if (uri == null || uri.scheme?.lowercase() !in setOf("http", "https") ||
                            uri.host.isNullOrBlank() || uri.userInfo != null
                        ) {
                            error = "Нужен корректный HTTP(S)-адрес без логина и пароля в URL"
                        } else {
                            error = null
                            browser.loadUrl(uri.toASCIIString())
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.plot, contentColor = colors.plotInverse)
                ) { Text("GO") }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = { if (browser.canGoBack()) browser.goBack() }, enabled = browser.canGoBack()) { Text("Назад") }
                Button(onClick = { browser.reload() }, enabled = currentUrl.isNotBlank()) { Text("Обновить") }
                Button(onClick = {
                    browser.evaluateJavascript(
                        "(function(){return document.body ? document.body.innerText.slice(0,12000) : '';})()"
                    ) { raw ->
                        pageText = try {
                            org.json.JSONTokener(raw ?: "\"\"").nextValue() as? String ?: ""
                        } catch (_: Exception) { "" }
                    }
                }, enabled = currentUrl.isNotBlank()) { Text("Читать страницу") }
            }
            Text(pageTitle, style = typography.titleMedium, color = colors.onSurface,
                modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp))
            error?.let { Text(it, color = colors.error, modifier = Modifier.padding(horizontal = HubSpacing.screenPadding)) }
            Text("ДЕЙСТВИЯ ПО CSS-СЕЛЕКТОРУ", style = typography.monoMedium, color = colors.plot,
                modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 10.dp))
            TextField(
                value = selector,
                onValueChange = { selector = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding),
                singleLine = true,
                label = { Text("CSS-селектор элемента или формы") }
            )
            TextField(
                value = fillValue,
                onValueChange = { fillValue = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 6.dp),
                label = { Text("Значение для заполнения") }
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        val safeSelector = org.json.JSONObject.quote(selector)
                        val safeValue = org.json.JSONObject.quote(fillValue)
                        browser.evaluateJavascript(
                            "(function(s,v){var e=document.querySelector(s);if(!e)return 'Элемент не найден';" +
                                "if(!('value' in e))return 'Элемент не является полем ввода';" +
                                "e.focus();e.value=v;e.dispatchEvent(new Event('input',{bubbles:true}));" +
                                "e.dispatchEvent(new Event('change',{bubbles:true}));return 'Поле заполнено';})($safeSelector,$safeValue)"
                        ) { raw -> actionResult = decodeJsString(raw) }
                    },
                    enabled = currentUrl.isNotBlank() && selector.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.plot, contentColor = colors.plotInverse)
                ) { Text("Заполнить") }
                Button(
                    onClick = { pendingAction = "click" },
                    enabled = currentUrl.isNotBlank() && selector.isNotBlank()
                ) { Text("Нажать…") }
                Button(
                    onClick = { pendingAction = "submit" },
                    enabled = currentUrl.isNotBlank() && selector.isNotBlank()
                ) { Text("Отправить…") }
            }
            actionResult?.let {
                Text(it, style = typography.monoSmall, color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 4.dp))
            }
            AndroidView(
                factory = { browser },
                modifier = Modifier.fillMaxWidth().height(520.dp)
            )
            if (pageText.isNotBlank()) {
                Text("ТЕКСТ СТРАНИЦЫ · ТОЛЬКО ЧТЕНИЕ", style = typography.monoMedium, color = colors.plot,
                    modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 10.dp))
                Text(pageText, style = typography.bodySmall, color = colors.onSurface,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding))
            }
            Button(
                onClick = { showClearConfirmation = true },
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.surface),
                shape = HubShape.none
            ) { Text("ОЧИСТИТЬ ДАННЫЕ БРАУЗЕРА") }
        }
    }

    pendingAction?.let { action ->
        AlertDialog(
            onDismissRequest = { pendingAction = null },
            title = { Text(if (action == "submit") "Отправить форму?" else "Нажать элемент?") },
            text = {
                Text("Селектор: $selector\n\nЭто действие выполняется в открытой авторизованной сессии сайта. Проверь селектор и последствия перед продолжением.")
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingAction = null
                    val safeSelector = org.json.JSONObject.quote(selector)
                    val script = if (action == "submit") {
                        "(function(s){var e=document.querySelector(s);if(!e)return 'Форма не найдена';" +
                            "if(!(e instanceof HTMLFormElement))return 'Селектор не указывает на форму';" +
                            "e.requestSubmit();return 'Отправка формы запрошена';})($safeSelector)"
                    } else {
                        "(function(s){var e=document.querySelector(s);if(!e)return 'Элемент не найден';" +
                            "e.click();return 'Нажатие выполнено';})($safeSelector)"
                    }
                    browser.evaluateJavascript(script) { raw -> actionResult = decodeJsString(raw) }
                }) { Text("Подтвердить действие") }
            },
            dismissButton = {
                TextButton(onClick = { pendingAction = null }) { Text("Отмена") }
            }
        )
    }

    if (showClearConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearConfirmation = false },
            title = { Text("Очистить браузерную сессию?") },
            text = { Text("Будут удалены cookies, локальное хранилище сайтов и кэш. Возможно, потребуется войти на сайты заново.") },
            confirmButton = {
                TextButton(onClick = {
                    showClearConfirmation = false
                    CookieManager.getInstance().removeAllCookies {
                        CookieManager.getInstance().flush()
                    }
                    WebStorage.getInstance().deleteAllData()
                    browser.clearCache(true)
                    browser.clearHistory()
                    browser.loadUrl("about:blank")
                    currentUrl = ""
                    address = "https://example.com"
                    pageTitle = "Сессия очищена"
                    pageText = ""
                    error = null
                }) { Text("Очистить") }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmation = false }) { Text("Отмена") }
            }
        )
    }
}


private fun decodeJsString(raw: String?): String {
    if (raw.isNullOrBlank() || raw == "null") return "Нет ответа от страницы"
    return try {
        org.json.JSONTokener(raw).nextValue() as? String ?: raw
    } catch (_: Exception) {
        raw
    }.take(500)
}
