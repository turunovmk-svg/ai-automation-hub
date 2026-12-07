package com.minis.aiautomationhub.ui

import android.content.Context
import android.view.ViewGroup
import android.os.Build
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebStorage
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.util.UUID

private data class BrowserTab(
    val id: String,
    val title: String,
    val url: String,
    val view: WebView? = null
)

/**
 * Foreground browser with up to three tabs. Each tab has a persistent, isolated WebView
 * profile when the installed WebView provider supports MULTI_PROFILE; older providers
 * fall back to the shared default profile. No JavaScript bridge to native APIs is exposed.
 */
@Composable
fun BrowserScreen(context: Context, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val colors = hubColors()
    val typography = hubTypography()
    val multiProfileSupported = remember(context) {
        WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
    }
    val restoredSession = remember(context) { BrowserSessionStore.load(context) }
    var tabs by remember {
        mutableStateOf(restoredSession.tabs.map { BrowserTab(it.id, it.title, it.url) })
    }
    var activeTabId by remember { mutableStateOf(restoredSession.activeTabId) }
    var address by remember { mutableStateOf(restoredSession.tabs.firstOrNull { it.id == restoredSession.activeTabId }?.url ?: "https://example.com") }
    var pageTitle by remember { mutableStateOf(restoredSession.tabs.firstOrNull { it.id == restoredSession.activeTabId }?.title ?: "Браузер") }
    var pageError by remember { mutableStateOf<String?>(null) }
    var showClearDataDialog by remember { mutableStateOf(false) }
    var activeWebView by remember { mutableStateOf<WebView?>(null) }
    val allViews = remember { mutableMapOf<String, WebView>() }
    val activeTab = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()

    LaunchedEffect(multiProfileSupported, restoredSession) {
        if (multiProfileSupported) {
            val retainedProfiles = restoredSession.tabs.map { BrowserSessionStore.profileNameForTab(it.id) }.toSet()
            runCatching { ProfileStore.getInstance().getAllProfileNames() }
                .getOrNull()
                ?.filter { it.startsWith("hub_") && it !in retainedProfiles }
                ?.forEach { profileName ->
                    runCatching { ProfileStore.getInstance().deleteProfile(profileName) }
                }
        }
    }

    SideEffect {
        BrowserSessionStore.save(
            context,
            BrowserSessionSnapshot(
                tabs = tabs.map { BrowserTabSnapshot(it.id, it.title, it.url) },
                activeTabId = activeTabId
            )
        )
    }

    fun updateTab(tabId: String, url: String? = null, title: String? = null, view: WebView? = null) {
        tabs = tabs.map { tab ->
            if (tab.id != tabId) tab else tab.copy(
                url = url ?: tab.url,
                title = title ?: tab.title,
                view = view ?: tab.view
            )
        }
    }

    fun navigate(raw: String) {
        val normalized = normalizeBrowserUrl(raw)
        if (normalized == null) {
            pageError = "Разрешены только HTTPS-адреса без встроенных логина и пароля."
            return
        }
        pageError = null
        address = normalized
        updateTab(activeTabId, url = normalized)
        activeWebView?.loadUrl(normalized)
    }

    fun createTab() {
        if (tabs.size >= 3) {
            pageError = "Для экономии памяти разрешено не более трёх вкладок."
            return
        }
        val id = "tab-${UUID.randomUUID()}"
        val tab = BrowserTab(id, "Новая вкладка", "https://example.com")
        tabs = tabs + tab
        activeTabId = id
        address = tab.url
        pageTitle = tab.title
        pageError = null
        activeWebView = null
    }

    fun closeTab(tabId: String) {
        if (tabs.size <= 1) {
            pageError = "Нельзя закрыть последнюю вкладку."
            return
        }
        allViews.remove(tabId)?.let { view ->
            (view.parent as? ViewGroup)?.removeView(view)
            view.stopLoading()
            view.clearCache(true)
            view.clearHistory()
            view.clearFormData()
            view.clearSslPreferences()
            view.destroy()
        }
        if (multiProfileSupported) {
            // A profile loaded in this process cannot be deleted through ProfileStore.
            // Clear its data now; orphan profile metadata is removed on a later process start.
            runCatching {
                ProfileStore.getInstance()
                    .getProfile(BrowserSessionStore.profileNameForTab(tabId))
                    ?.let { profile ->
                        profile.getWebStorage().deleteAllData()
                        profile.getCookieManager().removeAllCookies { profile.getCookieManager().flush() }
                    }
            }
        }
        val remaining = tabs.filterNot { it.id == tabId }
        tabs = remaining
        if (activeTabId == tabId) {
            val next = remaining.last()
            activeTabId = next.id
            address = next.url
            pageTitle = next.title
            activeWebView = next.view
        }
        pageError = null
    }

    BackHandler(enabled = activeWebView?.canGoBack() == true) {
        activeWebView?.goBack()
    }

    DisposableEffect(Unit) {
        onDispose {
            if (multiProfileSupported) {
                allViews.keys.toList().forEach { tabId ->
                    runCatching {
                        ProfileStore.getInstance()
                            .getProfile(BrowserSessionStore.profileNameForTab(tabId))
                            ?.getCookieManager()
                            ?.flush()
                    }
                }
            } else {
                CookieManager.getInstance().flush()
            }
            allViews.values.toList().forEach { view ->
                runCatching {
                    (view.parent as? ViewGroup)?.removeView(view)
                    view.stopLoading()
                    view.destroy()
                }
            }
            allViews.clear()
        }
    }

    Column(modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Назад в приложение") }
            Column(Modifier.weight(1f)) {
                Text("Браузер", style = typography.titleLarge, color = colors.onSurface)
                Text(pageTitle, style = typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1)
            }
            Button(onClick = { createTab() }, enabled = tabs.size < 3) { Text("+ Вкладка") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (multiProfileSupported) {
                    "У каждой вкладки отдельный профиль cookies и данных сайтов."
                } else {
                    "Этот WebView не поддерживает изоляцию профилей: вкладки используют общий профиль."
                },
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { showClearDataDialog = true }) { Text("Очистить данные") }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { tab ->
                if (tab.id == activeTabId) {
                    Button(onClick = { address = tab.url; pageTitle = tab.title }) {
                        Text(tab.title.take(16), maxLines = 1)
                    }
                } else {
                    TextButton(onClick = {
                        activeTabId = tab.id
                        address = tab.url
                        pageTitle = tab.title
                        activeWebView = tab.view
                        pageError = null
                    }) { Text(tab.title.take(16), maxLines = 1) }
                }
                IconButton(onClick = { closeTab(tab.id) }, enabled = tabs.size > 1) {
                    Icon(Icons.Default.Close, contentDescription = "Закрыть вкладку")
                }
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
            IconButton(onClick = { activeWebView?.takeIf { it.canGoBack() }?.goBack() }, enabled = activeWebView?.canGoBack() == true) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Назад по истории")
            }
            IconButton(onClick = { activeWebView?.takeIf { it.canGoForward() }?.goForward() }, enabled = activeWebView?.canGoForward() == true) {
                Icon(Icons.Default.ArrowForward, contentDescription = "Вперёд")
            }
            IconButton(onClick = { activeWebView?.reload() }) {
                Icon(Icons.Default.Refresh, contentDescription = "Обновить")
            }
            Text("Авторизация хранится в профиле WebView", style = typography.bodySmall, color = colors.onSurfaceVariant)
        }
        pageError?.let { Text(it, color = colors.error, style = typography.bodySmall) }
        key(activeTab.id) {
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f),
                factory = { viewContext ->
                    val existing = allViews[activeTab.id] ?: activeTab.view
                    val view = existing ?: WebView(viewContext).apply {
                        if (multiProfileSupported) {
                            val profileName = BrowserSessionStore.profileNameForTab(activeTab.id)
                            WebViewCompat.setProfile(this, profileName)
                        }
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        if (Build.VERSION.SDK_INT >= 26) settings.safeBrowsingEnabled = true
                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                if (normalizeBrowserUrl(request.url.toString()) == null) {
                                    pageError = "Переход заблокирован: для защиты данных разрешён только HTTPS."
                                    return true
                                }
                                return false
                            }

                            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                                super.onPageStarted(view, url, favicon)
                                if (!url.isNullOrBlank()) {
                                    address = url
                                    updateTab(activeTab.id, url = url)
                                }
                                pageError = null
                            }

                            override fun onPageFinished(view: WebView, url: String?) {
                                super.onPageFinished(view, url)
                                val title = view.title?.takeIf { it.isNotBlank() } ?: "Браузер"
                                pageTitle = title
                                if (!url.isNullOrBlank()) address = url
                                updateTab(activeTab.id, url = url, title = title, view = view)
                                if (multiProfileSupported) {
                                    ProfileStore.getInstance()
                                        .getProfile(BrowserSessionStore.profileNameForTab(activeTab.id))
                                        ?.getCookieManager()
                                        ?.flush()
                                } else {
                                    CookieManager.getInstance().flush()
                                }
                            }
                        }
                    }
                    allViews[activeTab.id] = view
                    if (existing == null) view.loadUrl(activeTab.url)
                    view
                }
            )
        }
        SideEffect {
            val currentView = allViews[activeTab.id] ?: activeTab.view
            if (currentView != null) {
                if (activeWebView !== currentView) activeWebView = currentView
                if (activeTab.view !== currentView) updateTab(activeTab.id, view = currentView)
            }
        }
    }

    if (showClearDataDialog) {
        AlertDialog(
            onDismissRequest = { showClearDataDialog = false },
            title = { Text("Очистить данные браузера?") },
            text = {
                Text("Будут удалены cookies, данные сайтов, кэш и история всех вкладок. Это может завершить авторизацию на сайтах.")
            },
            confirmButton = {
                Button(onClick = {
                    allViews.values.forEach { view ->
                        view.clearCache(true)
                        view.clearHistory()
                        view.clearFormData()
                        view.clearSslPreferences()
                    }
                    val finishClear = {
                        allViews.values.forEach { view -> view.loadUrl("https://example.com") }
                        tabs = tabs.map { it.copy(title = "Новая вкладка", url = "https://example.com") }
                        address = "https://example.com"
                        pageTitle = "Браузер"
                        pageError = "Запрос очистки профилей выполнен; удаление части данных может завершиться асинхронно."
                        showClearDataDialog = false
                    }
                    if (multiProfileSupported) {
                        val profiles = tabs.map { BrowserSessionStore.profileNameForTab(it.id) }.distinct()
                            .mapNotNull { ProfileStore.getInstance().getProfile(it) }
                        WebStorage.getInstance().deleteAllData()
                        profiles.forEach { it.getWebStorage().deleteAllData() }
                        val remaining = java.util.concurrent.atomic.AtomicInteger(profiles.size + 1)
                        val finishWhenComplete = {
                            if (remaining.decrementAndGet() == 0) finishClear()
                        }
                        CookieManager.getInstance().removeAllCookies {
                            CookieManager.getInstance().flush()
                            finishWhenComplete()
                        }
                        profiles.forEach { profile ->
                            profile.getCookieManager().removeAllCookies {
                                profile.getCookieManager().flush()
                                finishWhenComplete()
                            }
                        }
                    } else {
                        WebStorage.getInstance().deleteAllData()
                        CookieManager.getInstance().removeAllCookies {
                            CookieManager.getInstance().flush()
                            finishClear()
                        }
                    }
                }) { Text("Очистить") }
            },
            dismissButton = {
                TextButton(onClick = { showClearDataDialog = false }) { Text("Отмена") }
            }
        )
    }
}
