package com.minis.aiautomationhub.ui

import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebResourceRequest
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.net.URI
import com.minis.aiautomationhub.ai.HttpAiProvider
import com.minis.aiautomationhub.script.AppSecrets
import com.minis.aiautomationhub.script.SecretStore
import com.minis.aiautomationhub.script.PinnedWebViewProxy
import com.minis.aiautomationhub.script.BrowserSession
import com.minis.aiautomationhub.script.BrowserProfileCatalog
import com.minis.aiautomationhub.script.BrowserActionRequest
import com.minis.aiautomationhub.script.BrowserActionResult
import com.minis.aiautomationhub.script.BrowserAutomationCoordinator
import com.minis.aiautomationhub.script.BrowserOperation
import com.minis.aiautomationhub.script.BrowserNavigationValidationGate
import com.minis.aiautomationhub.script.confirmationPrompt
import com.minis.aiautomationhub.script.requiresExplicitConfirmation
import com.minis.aiautomationhub.script.isSecureBrowserUrl
import com.minis.aiautomationhub.script.isBrowserConfirmationStillValid
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.maskUrlForLog
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptRunner
import com.minis.aiautomationhub.script.UrlGuard
import java.net.InetAddress
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * User-controlled authenticated WebView. It deliberately exposes no JavaScript bridge:
 * page content is read-only and no site script can call native app APIs.
 * Workflow browser steps are dispatched through the coordinator; all mutating operations
 * require an explicit in-app confirmation before the WebView executes them.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen() {
    val context = LocalContext.current
    val colors = hubColors()
    val typography = hubTypography()
    val repository = remember { ScriptRepository.getInstance(context) }
    val scope = rememberCoroutineScope()
    val aiPrefs = remember { context.getSharedPreferences("ai_automation_hub_ai", Context.MODE_PRIVATE) }
    var browserAiTask by remember { mutableStateOf("") }
    var showAiPageConsent by remember { mutableStateOf(false) }
    var aiSuggestionBusy by remember { mutableStateOf(false) }
    var aiSuggestionMessage by remember { mutableStateOf<String?>(null) }
    var availableScripts by remember { mutableStateOf(repository.getScripts()) }
    var showScripts by remember { mutableStateOf(false) }
    val browserPrefs = remember { context.getSharedPreferences("browser_manager", Context.MODE_PRIVATE) }
    var selectedBrowserProfile by remember {
        mutableStateOf(
            browserPrefs.getString("active_profile", "main")
                ?.takeIf { BrowserProfileCatalog.isKnown(it) } ?: "main"
        )
    }

    // Scenarios can change in Routes while the browser remains on the back stack.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, repository) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                availableScripts = repository.getScripts()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var runningScriptId by remember { mutableStateOf<String?>(null) }
    var runMessage by remember { mutableStateOf<String?>(null) }
    var confirmationPrompt by remember { mutableStateOf<String?>(null) }
    var confirmationDecision by remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
    var address by remember { mutableStateOf("https://example.com") }
    var currentUrl by remember { mutableStateOf("") }
    var pageTitle by remember { mutableStateOf("Готов к переходу") }
    var pageText by remember { mutableStateOf("") }
    var pageGeneration by remember { mutableStateOf(0) }
    var navigationStartedAtNanos by remember { mutableStateOf(System.nanoTime()) }
    var error by remember { mutableStateOf<String?>(null) }
    var showClearConfirmation by remember { mutableStateOf(false) }
    var clearingSession by remember { mutableStateOf(false) }
    var pendingAction by remember { mutableStateOf<String?>(null) }
    // Bind a manual write confirmation to the exact page/document and input snapshot.
    var pendingActionOrigin by remember { mutableStateOf<String?>(null) }
    var pendingActionUrl by remember { mutableStateOf<String?>(null) }
    var pendingActionGeneration by remember { mutableStateOf<Int?>(null) }
    var pendingActionSelector by remember { mutableStateOf<String?>(null) }
    var pendingActionValue by remember { mutableStateOf<String?>(null) }
    var selector by remember { mutableStateOf("") }
    var fillValue by remember { mutableStateOf("") }
    var actionResult by remember { mutableStateOf<String?>(null) }
    var proxyReady by remember { mutableStateOf(false) }
    var proxyTransportVerified by remember { mutableStateOf(false) }
    var proxyVerified by remember { mutableStateOf(false) }
    var pageLoading by remember { mutableStateOf(false) }
    var proxyStatus by remember { mutableStateOf("Подготовка защищённого соединения…") }
    // Use a dedicated WebView profile so browser cookies/storage never fall back to the app's default profile.
    // If multi-profile is unavailable, browser navigation remains fail-closed instead of silently sharing cookies.
    val browserSession = remember(selectedBrowserProfile) {
        BrowserSession.createIfSupported(BrowserProfileCatalog.sessionId(selectedBrowserProfile))
    }
    val pinnedProxy = remember { PinnedWebViewProxy() }
    val navigationGate = remember { BrowserNavigationValidationGate() }

    val browser = remember(selectedBrowserProfile, browserSession) {
        WebView(context).apply {
            browserSession?.attachTo(this)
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
                    val target = request.url.toString()
                    // The pinned proxy intentionally supports HTTPS CONNECT on port 443 only.
                    // Reject HTTP before WebView can attempt a request that the proxy cannot pin.
                    if (!isSecureBrowserUrl(target)) {
                        error = "Разрешены только корректные HTTPS-адреса без встроенных учётных данных"
                        return true
                    }
                    // Installation readiness permits a navigation attempt; transport proof
                    // is reset per document and must be re-established before browser actions.
                    if (!proxyReady) {
                        error = "Переход заблокирован: защищённый прокси ещё не установлен."
                        return true
                    }
                    // Validate clicked links and redirects off the UI thread. A browser
                    // workflow must not be able to read local routers or cloud metadata.
                    val ticket = navigationGate.beginValidation()
                    scope.launch {
                        val problem = withContext(Dispatchers.IO) { validateSafeBrowserUrl(target) }
                        if (!navigationGate.isCurrent(ticket)) return@launch
                        if (problem == null) {
                            view.post {
                                if (navigationGate.isCurrent(ticket) && view.url != target) view.loadUrl(target)
                            }
                        } else {
                            error = "Переход заблокирован: $problem"
                        }
                    }
                    return true
                }

                @Suppress("DEPRECATION")
                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): android.webkit.WebResourceResponse? {
                    // Apply the same network-target policy to subresources, XHR/fetch,
                    // and frames—not only top-level navigation. Otherwise a public page
                    // could still probe routers or cloud metadata through embedded requests.
                    val target = request.url.toString()
                    // Subresources use the same HTTPS-only policy as top-level navigation.
                    if (!isSecureBrowserUrl(target)) {
                        return android.webkit.WebResourceResponse(
                            "text/plain", "utf-8", 403, "Forbidden",
                            mapOf("Cache-Control" to "no-store"),
                            java.io.ByteArrayInputStream("Blocked by browser URL policy".toByteArray(Charsets.UTF_8))
                        )
                    }
                    val problem = validateSafeBrowserUrl(target)
                    if (problem == null) return null
                    return android.webkit.WebResourceResponse(
                        "text/plain",
                        "utf-8",
                        403,
                        "Forbidden",
                        mapOf("Cache-Control" to "no-store"),
                        java.io.ByteArrayInputStream("Blocked by browser URL policy".toByteArray(Charsets.UTF_8))
                    )
                }

                override fun onReceivedError(
                    view: WebView,
                    request: WebResourceRequest,
                    webError: android.webkit.WebResourceError
                ) {
                    if (request.isForMainFrame) {
                        proxyVerified = false
                        pageLoading = false
                        error = "Сайт не загрузился: сетевой запрос завершился ошибкой. Проверьте адрес и соединение."
                    }
                }

                override fun onReceivedHttpError(
                    view: WebView,
                    request: WebResourceRequest,
                    response: android.webkit.WebResourceResponse
                ) {
                    if (request.isForMainFrame && response.statusCode >= 400) {
                        proxyVerified = false
                        pageLoading = false
                        error = "Сайт вернул HTTP ${response.statusCode}; действия на странице заблокированы."
                    }
                }

                override fun onReceivedSslError(
                    view: WebView,
                    handler: android.webkit.SslErrorHandler,
                    sslError: android.net.http.SslError
                ) {
                    // Never offer an override for certificate errors: this browser may
                    // hold authenticated sessions and run user-approved mutations.
                    handler.cancel()
                    proxyVerified = false
                    error = "TLS-соединение отклонено: сертификат сайта недействителен или не доверен. Продолжение заблокировано."
                }

                override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                    // A document transition invalidates pending URL-validation work.
                    navigationGate.invalidate()
                    // Revalidate the actual network route for each new document before allowing actions.
                    proxyVerified = false
                    proxyTransportVerified = false
                    pageLoading = true
                    navigationStartedAtNanos = System.nanoTime()
                    // Publish the target origin before page scripts can trigger workflow actions.
                    currentUrl = url
                    pageGeneration++
                    pageText = ""
                    aiSuggestionMessage = null
                    selector = ""
                    fillValue = ""
                    // Clear the previous navigation's message before attempting the new
                    // document. Do not clear it in onPageFinished: WebView may finish an
                    // interstitial/error page after onReceivedSslError has cancelled TLS.
                    error = null
                }

                override fun onPageFinished(view: WebView, url: String) {
                    pageLoading = false
                    currentUrl = url
                    address = url
                    pageTitle = view.title?.takeIf { it.isNotBlank() } ?: url
                    val pageHost = runCatching { URI(url).host }.getOrNull()
                    if (url.startsWith("https://", ignoreCase = true) &&
                        pinnedProxy.hasObservedTunnelFor(pageHost, navigationStartedAtNanos) && error == null
                    ) {
                        proxyVerified = true
                        proxyTransportVerified = true
                        proxyStatus = "CONNECT через локальный прокси наблюдался для текущего хоста · IP WebView не подтверждён"
                    } else if (url.startsWith("https://", ignoreCase = true) &&
                        !pinnedProxy.hasObservedTunnelFor(pageHost, navigationStartedAtNanos)
                    ) {
                        proxyVerified = false
                        proxyReady = false
                        proxyStatus = "Реальный CONNECT текущего сайта через закрепляющий прокси не подтверждён. Навигация заблокирована."
                        error = "Нельзя подтвердить, что WebView использовал закреплённый IP для этого хоста. Перезапустите Browser Manager."
                    }
                    // Keep errors raised during this navigation visible, especially TLS
                    // certificate failures. A finished error page is not a successful load.
                }
            }
        }
    }
    suspend fun executeBrowserRequestWithNavigationWait(request: BrowserActionRequest): BrowserActionResult {
        if (!proxyReady || !proxyVerified) {
            return BrowserActionResult(false, "Защищённое соединение текущей страницы не подтверждено.")
        }
        val urlBefore = browser.url.orEmpty()
        val generationBefore = pageGeneration
        val result = executeBrowserRequest(browser, request)
        if (!result.success || request.operation !in setOf(BrowserOperation.CLICK, BrowserOperation.SUBMIT)) {
            return result
        }
        // JS can report a successful click before the WebView starts the resulting navigation.
        // Allow the callback to arrive, then wait for the new document's pinned CONNECT proof.
        kotlinx.coroutines.delay(500)
        val navigationPending = pageLoading || !proxyVerified ||
            pageGeneration != generationBefore || browser.url.orEmpty() != urlBefore
        if (!navigationPending) return result
        val ready = kotlinx.coroutines.withTimeoutOrNull(20_000) {
            while (pageLoading || (!proxyVerified && error == null)) {
                kotlinx.coroutines.delay(50)
            }
            proxyVerified && error == null
        } ?: false
        return if (ready) result else BrowserActionResult(
            false,
            "Переход не завершился защищённой загрузкой. Следующий шаг остановлен."
        )
    }

    androidx.compose.runtime.LaunchedEffect(pinnedProxy) {
        if (browserSession == null) {
            proxyReady = false
            proxyVerified = false
            proxyTransportVerified = false
            proxyStatus = "Изолированные профили WebView не поддерживаются этой версией WebView; браузер заблокирован."
            error = "Browser Manager требует поддержку MULTI_PROFILE для изоляции cookies и локального хранилища. Обновите Android System WebView."
            return@LaunchedEffect
        }
        try {
            pinnedProxy.install()
            proxyReady = true
            proxyVerified = false
            proxyTransportVerified = false
            proxyStatus = "Прокси установлен · сначала подтвердите реальный CONNECT в браузере"
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            proxyReady = false
            proxyVerified = false
            proxyTransportVerified = false
            proxyStatus = "Защищённый браузер недоступен: прокси/закрепление IP не поддерживается. Навигация заблокирована."
        }
    }
    // ProxyController is process-wide, not per WebView. Keep one proxy alive while
    // profiles/WebViews are switched; otherwise a stale WebView disposal can clear
    // the override installed for the replacement profile.
    DisposableEffect(pinnedProxy) {
        onDispose { pinnedProxy.close() }
    }

    DisposableEffect(browser) {
        // Compose state is shared across profile-scoped WebViews. Clear it synchronously
        // before publishing the new owner, so the previous profile's URL/approval cannot
        // be attributed to the new profile during the LaunchedEffect setup window.
        // Keep proxyReady unchanged: the process-wide proxy survives profile switches and
        // its one-time installation effect is intentionally not restarted for each WebView.
        proxyVerified = false
        proxyTransportVerified = false
        pageLoading = false
        currentUrl = ""
        address = "https://example.com"
        pageTitle = "Профиль переключён"
        pageText = ""
        error = null
        pageGeneration++
        navigationGate.invalidate()
        confirmationDecision?.complete(false)
        confirmationDecision = null
        confirmationPrompt = null
        aiSuggestionMessage = null
        selector = ""
        fillValue = ""
        proxyStatus = "Профиль переключён · проверка защищённого соединения…"

        BrowserAutomationCoordinator.register(
            ownerToken = browser,
            currentOrigin = { secureOrigin(currentUrl) },
            currentUrl = { currentUrl },
            currentPageGeneration = { pageGeneration },
            profileId = selectedBrowserProfile
        ) { request ->
            if (!proxyReady || !proxyVerified) {
                BrowserActionResult(false, "Закреплённый сетевой путь текущей страницы не подтверждён; действие не выполнено.")
            } else if (!request.operation.requiresExplicitConfirmation()) {
                executeBrowserRequestWithNavigationWait(request)
            } else if (request.confirmationAlreadyGranted) {
                val activePage = withContext(Dispatchers.Main.immediate) {
                    val activeUrl = browser.url.orEmpty()
                    Triple(activeUrl, pageGeneration, secureOrigin(activeUrl))
                }
                val (activeUrl, activeGeneration, activeOrigin) = activePage
                if (activeOrigin == null || request.confirmedOrigin.isNullOrBlank() ||
                    !request.confirmedOrigin.equals(activeOrigin, ignoreCase = true) ||
                    request.confirmedUrl.isNullOrBlank() || request.confirmedUrl != activeUrl ||
                    request.confirmedPageGeneration == null ||
                    request.confirmedPageGeneration != activeGeneration) {
                    BrowserActionResult(false, "Страница изменилась после подтверждения. Запусти шаг заново.")
                } else executeBrowserRequestWithNavigationWait(request)
            } else {
                val deferred = CompletableDeferred<Boolean>()
                val (confirmedUrl, confirmedGeneration) = withContext(Dispatchers.Main.immediate) {
                    browser.url.orEmpty() to pageGeneration
                }
                val origin = secureOrigin(confirmedUrl) ?: "неизвестный сайт"
                withContext(Dispatchers.Main.immediate) {
                    if (confirmationDecision != null) deferred.complete(false)
                    else {
                        confirmationPrompt = request.operation.confirmationPrompt(origin, request.selector)
                        confirmationDecision = deferred
                    }
                }
                try {
                    if (!deferred.await()) {
                        BrowserActionResult(false, "Действие отклонено пользователем")
                    } else {
                        val stillSameDocument = withContext(Dispatchers.Main.immediate) {
                            val actualUrl = browser.url.orEmpty()
                            isBrowserConfirmationStillValid(
                                expectedUrl = confirmedUrl,
                                actualUrl = actualUrl,
                                expectedGeneration = confirmedGeneration,
                                actualGeneration = pageGeneration,
                                expectedOrigin = origin,
                                actualOrigin = secureOrigin(actualUrl)
                            )
                        }
                        if (!stillSameDocument) {
                            BrowserActionResult(false, "Страница изменилась после подтверждения. Действие отменено.")
                        } else executeBrowserRequestWithNavigationWait(request)
                    }
                } finally {
                    withContext(Dispatchers.Main.immediate) {
                        if (confirmationDecision === deferred) {
                            confirmationDecision = null
                            confirmationPrompt = null
                        }
                    }
                }
            }
        }
        onDispose {
            BrowserAutomationCoordinator.unregister(browser)
            browser.stopLoading()
            browser.webViewClient = WebViewClient()
            browser.destroy()
        }
    }

    fun runScenario(script: ScriptDefinition) {
        if (runningScriptId != null) return
        runningScriptId = script.id
        runMessage = "Запуск сценария «${script.name}»…"
        showScripts = false
        scope.launch {
            try {
                val result = ScriptRunner(context).run(
                    script,
                    confirmationHandler = { _, prompt ->
                        val deferred = CompletableDeferred<Boolean>()
                        withContext(Dispatchers.Main.immediate) {
                            confirmationPrompt = prompt
                            confirmationDecision = deferred
                        }
                        try {
                            deferred.await()
                        } finally {
                            withContext(Dispatchers.Main.immediate) {
                                if (confirmationDecision === deferred) {
                                    confirmationDecision = null
                                    confirmationPrompt = null
                                }
                            }
                        }
                    }
                )
                runMessage = "${script.name}: ${result.status}" +
                    (if (result.error != null) " · подробности в журнале выполнения" else "")
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                runMessage = "Не удалось запустить сценарий"
            } finally {
                runningScriptId = null
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
    ) {
        commonSheet(fillAvailableHeight = false) {
            commonMarginalia("ЛИСТ 015 · BROWSER MANAGER · USER SESSION")
            commonMasthead(
                title = "Browser Manager",
                subtitle = "АВТОРИЗОВАННАЯ СЕССИЯ · РУЧНОЙ КОНТРОЛЬ"
            )
            Text(
                "Войди на сайт вручную. Разрешены только HTTPS-соединения на порту 443. Локальный CONNECT-шлюз проверяет полный DNS-ответ и открывает собственный сокет на проверенный IP; TLS остаётся между WebView и сайтом. Наблюдение CONNECT не доказывает IP фактического сокета WebView. Если обязательный proxy override не поддерживается, навигация блокируется.",
                style = typography.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp)
            )

            Text("ИЗОЛИРОВАННЫЙ ПРОФИЛЬ", style = typography.monoMedium, color = colors.plot,
                modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BrowserProfileCatalog.options.forEach { profile ->
                    Button(
                        onClick = {
                            if (selectedBrowserProfile != profile.id && runningScriptId == null) {
                                confirmationDecision?.complete(false)
                                pendingAction = null
                                pendingActionOrigin = null
                                pendingActionUrl = null
                                pendingActionGeneration = null
                                pendingActionSelector = null
                                pendingActionValue = null
                                navigationGate.invalidate()
                                selectedBrowserProfile = profile.id
                                browserPrefs.edit().putString("active_profile", profile.id).apply()
                                currentUrl = ""
                                pageText = ""
                                pageTitle = "Профиль " + profile.label.lowercase() + " · готов к переходу"
                                pageGeneration = 0
                                address = "https://example.com"
                                selector = ""
                                fillValue = ""
                                actionResult = null
                                error = null
                                // The proxy override is shared across profiles and stays installed.
                                // Only page-level tunnel proof must be re-established for the new WebView.
                                proxyVerified = false
                                // A transport proof from the previous WebView/profile must
                                // never keep the new profile's navigation control enabled.
                                proxyTransportVerified = false
                                proxyStatus = "Профиль переключён · подтвердите защищённый CONNECT новой страницы"
                            }
                        },
                        enabled = runningScriptId == null,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selectedBrowserProfile == profile.id) colors.plot else colors.surfaceElevated,
                            contentColor = if (selectedBrowserProfile == profile.id) colors.plotInverse else colors.onSurface
                        ),
                        shape = HubShape.none
                    ) { Text(profile.label) }
                }
            }
            Text(proxyStatus, style = typography.monoSmall, color = if (proxyVerified) colors.plot else colors.warning, modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 6.dp))
            Button(
                onClick = {
                    availableScripts = repository.getScripts()
                    showScripts = !showScripts
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.plot, contentColor = colors.plotInverse),
                shape = HubShape.none
            ) { Text(if (showScripts) "СКРЫТЬ СЦЕНАРИИ" else "ЗАПУСТИТЬ СЦЕНАРИЙ В ЭТОЙ СЕССИИ") }
            if (showScripts) {
                if (availableScripts.isEmpty()) {
                    Text("Сначала создай сценарий в разделе «Маршруты».", color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp))
                }
                availableScripts.forEach { script ->
                    Button(
                        onClick = { runScenario(script) },
                        enabled = runningScriptId == null,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 3.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.onSurface),
                        shape = HubShape.none
                    ) { Text("${script.name} · ${script.steps.size} шагов") }
                }
            }
            runningScriptId?.let { id ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Выполняется: $id", style = typography.monoSmall, color = colors.plot, modifier = Modifier.weight(1f))
                    Button(onClick = {
                        ScriptRunner(context).cancel(id)
                        confirmationDecision?.complete(false)
                    }) { Text("ОТМЕНА") }
                }
            }
            runMessage?.let {
                Text(it, style = typography.monoSmall, color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 6.dp))
            }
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
                    enabled = proxyReady && proxyTransportVerified,
                    onClick = {
                        if (!proxyReady) {
                            error = "Переход заблокирован: защищённый сетевой шлюз ещё не готов."
                            return@Button
                        }
                        val entered = address.trim().let {
                            if (it.startsWith("http://", true) || it.startsWith("https://", true)) it else "https://$it"
                        }
                        val uri = try { URI(entered) } catch (_: Exception) { null }
                        if (uri == null || uri.scheme?.lowercase() !in setOf("http", "https") ||
                            uri.host.isNullOrBlank() || uri.userInfo != null
                        ) {
                            error = "Нужен корректный HTTP(S)-адрес без логина и пароля в URL"
                        } else {
                            val target = uri.toASCIIString()
                            error = "Проверка адреса…"
                            val ticket = navigationGate.beginValidation()
                            scope.launch {
                                val problem = withContext(Dispatchers.IO) { validateSafeBrowserUrl(target) }
                                if (!navigationGate.isCurrent(ticket)) return@launch
                                if (problem == null) {
                                    error = null
                                    browser.loadUrl(target)
                                } else {
                                    error = "Переход заблокирован: $problem"
                                }
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.plot, contentColor = colors.plotInverse)
                ) { Text("GO") }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = { if (browser.canGoBack()) browser.goBack() }, enabled = proxyVerified && browser.canGoBack()) { Text("Назад") }
                Button(onClick = { browser.reload() }, enabled = proxyVerified && currentUrl.isNotBlank()) { Text("Обновить") }
                Button(onClick = {
                    browser.evaluateJavascript(
                        "(function(){return document.body ? document.body.innerText.slice(0,12000) : '';})()"
                    ) { raw ->
                        pageText = try {
                            org.json.JSONTokener(raw ?: "\"\"").nextValue() as? String ?: ""
                        } catch (_: Exception) { "" }
                    }
                }, enabled = proxyVerified && currentUrl.isNotBlank()) { Text("Читать страницу") }
            }
            if (proxyReady && !proxyTransportVerified) {
                Button(
                    onClick = {
                        val probeUrl = "https://example.com/"
                        error = "Проверяется реальный HTTPS CONNECT через закрепляющий прокси…"
                        scope.launch {
                            val problem = withContext(Dispatchers.IO) { validateSafeBrowserUrl(probeUrl) }
                            if (problem == null && proxyReady) {
                                address = probeUrl
                                browser.loadUrl(probeUrl)
                            } else {
                                error = "Проверка защищённого канала не пройдена: ${problem ?: "прокси недоступен"}"
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.plot, contentColor = colors.plotInverse),
                    shape = HubShape.none
                ) { Text("ПРОВЕРИТЬ ЗАЩИЩЁННЫЙ КАНАЛ") }
            }
            Text(pageTitle, style = typography.titleMedium, color = colors.onSurface,
                modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp))
            error?.let { Text(it, color = colors.error, modifier = Modifier.padding(horizontal = HubSpacing.screenPadding)) }
            Text("ПОМОЩЬ AI ПО ТЕКУЩЕЙ СТРАНИЦЕ", style = typography.monoMedium, color = colors.plot,
                modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 10.dp))
            TextField(
                value = browserAiTask,
                onValueChange = { browserAiTask = it.take(1_000) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding),
                label = { Text("Что нужно сделать на этой странице?") },
                minLines = 2,
                maxLines = 3
            )
            Button(
                onClick = { showAiPageConsent = true },
                enabled = proxyVerified && currentUrl.startsWith("https://", ignoreCase = true) &&
                    pageText.isNotBlank() && browserAiTask.isNotBlank() && !aiSuggestionBusy,
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.onSurface),
                shape = HubShape.none
            ) { Text(if (aiSuggestionBusy) "AI АНАЛИЗИРУЕТ СТРАНИЦУ…" else "ПРЕДЛОЖИТЬ СЛЕДУЮЩЕЕ ДЕЙСТВИЕ") }
            aiSuggestionMessage?.let {
                Text(it, style = typography.bodySmall, color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 6.dp))
            }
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
                        pendingAction = "fill"
                        pendingActionOrigin = secureOrigin(browser.url.orEmpty())
                        pendingActionUrl = browser.url.orEmpty()
                        pendingActionGeneration = pageGeneration
                        pendingActionSelector = selector
                        pendingActionValue = fillValue
                    },
                    enabled = proxyVerified && currentUrl.isNotBlank() && selector.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.plot, contentColor = colors.plotInverse)
                ) { Text("Заполнить…") }
                Button(
                    onClick = {
                        pendingAction = "click"
                        pendingActionOrigin = secureOrigin(browser.url.orEmpty())
                        pendingActionUrl = browser.url.orEmpty()
                        pendingActionGeneration = pageGeneration
                        pendingActionSelector = selector
                        pendingActionValue = fillValue
                    },
                    enabled = proxyVerified && currentUrl.isNotBlank() && selector.isNotBlank()
                ) { Text("Нажать…") }
                Button(
                    onClick = {
                        pendingAction = "submit"
                        pendingActionOrigin = secureOrigin(browser.url.orEmpty())
                        pendingActionUrl = browser.url.orEmpty()
                        pendingActionGeneration = pageGeneration
                        pendingActionSelector = selector
                        pendingActionValue = fillValue
                    },
                    enabled = proxyVerified && currentUrl.isNotBlank() && selector.isNotBlank()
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

    if (showAiPageConsent) {
        AlertDialog(
            onDismissRequest = { showAiPageConsent = false },
            title = { Text("Передать текст страницы AI-провайдеру?") },
            text = { Text("Будут отправлены задача, URL и до 12 000 символов видимого текста текущей страницы на настроенный AI endpoint. Страница может содержать личные данные. Сайт рассматривается как недоверенный источник; AI только предложит действие, ничего не нажмёт и не отправит автоматически.") },
            confirmButton = {
                TextButton(onClick = {
                    showAiPageConsent = false
                    aiSuggestionBusy = true
                    aiSuggestionMessage = null
                    val taskSnapshot = browserAiTask
                    val currentUrlSnapshot = currentUrl
                    val urlSnapshot = maskUrlForLog(currentUrlSnapshot)
                    val pageTextSnapshot = pageText.take(12_000)
                    val pageGenerationSnapshot = pageGeneration
                    scope.launch {
                        val requestJob = currentCoroutineContext()[Job]
                        try {
                            val suggestion = withContext(Dispatchers.IO) {
                                val provider = HttpAiProvider(
                                    baseUrl = aiPrefs.getString("base_url", "").orEmpty(),
                                    model = aiPrefs.getString("model", "").orEmpty(),
                                    apiKeySecretName = aiPrefs.getString("secret_name", "AI_API_KEY").orEmpty(),
                                    secretStore = object : SecretStore {
                                        override fun get(name: String) = AppSecrets.get(name)
                                        override fun put(name: String, value: String) = AppSecrets.put(name, value)
                                        override fun delete(name: String) = AppSecrets.delete(name)
                                        override fun names() = AppSecrets.names()
                                        override fun replaceAll(values: Map<String, String>) = AppSecrets.replaceAll(values)
                                    }
                                )
                                provider.suggestBrowserAction(taskSnapshot, urlSnapshot, pageTextSnapshot) { requestJob?.isActive != true }
                            }
                            if (pageGeneration != pageGenerationSnapshot || currentUrl != currentUrlSnapshot) {
                                aiSuggestionMessage = "Страница изменилась во время анализа. Запросите предложение заново для текущей страницы."
                            } else {
                                selector = suggestion.selector
                                fillValue = suggestion.value
                                aiSuggestionMessage = "Предложение AI: ${suggestion.operation} · ${suggestion.explanation}. Селектор заполнен, действие НЕ выполнено. Проверьте его и нажмите нужную кнопку."
                            }
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            aiSuggestionMessage = "AI не смог предложить действие. Проверьте endpoint, модель, ключ и содержимое страницы."
                        } finally {
                            aiSuggestionBusy = false
                        }
                    }
                }) { Text("Передать текст и предложить действие") }
            },
            dismissButton = {
                TextButton(onClick = { showAiPageConsent = false }) { Text("Не отправлять") }
            }
        )
    }

    pendingAction?.let { action ->
        fun clearPendingAction() {
            pendingAction = null
            pendingActionOrigin = null
            pendingActionUrl = null
            pendingActionGeneration = null
            pendingActionSelector = null
            pendingActionValue = null
        }
        AlertDialog(
            onDismissRequest = { clearPendingAction() },
            title = {
                Text(
                    when (action) {
                        "fill" -> "Заполнить поле?"
                        "submit" -> "Отправить форму?"
                        else -> "Нажать элемент?"
                    }
                )
            },
            text = {
                Text("Селектор: ${pendingActionSelector.orEmpty()}\n\n${if (action == "fill") "Будет изменено значение поля (само значение здесь не отображается)." else "Это действие выполняется в открытой авторизованной сессии сайта. Проверь последствия перед продолжением."}")
            },
            confirmButton = {
                TextButton(onClick = {
                    val confirmedOrigin = pendingActionOrigin
                    val confirmedUrl = pendingActionUrl
                    val confirmedGeneration = pendingActionGeneration
                    val confirmedSelector = pendingActionSelector.orEmpty()
                    val confirmedValue = pendingActionValue.orEmpty()
                    clearPendingAction()
                    scope.launch {
                        val currentUrlNow = browser.url.orEmpty()
                        val samePage = !confirmedOrigin.isNullOrBlank() &&
                            secureOrigin(currentUrlNow) == confirmedOrigin &&
                            currentUrlNow == confirmedUrl &&
                            pageGeneration == confirmedGeneration &&
                            proxyReady && proxyVerified
                        if (!samePage) {
                            actionResult = "Действие отменено: страница или защищённое соединение изменились после подтверждения."
                        } else {
                            val operation = when (action) {
                                "fill" -> BrowserOperation.FILL
                                "submit" -> BrowserOperation.SUBMIT
                                else -> BrowserOperation.CLICK
                            }
                            val result = BrowserAutomationCoordinator.execute(
                                BrowserActionRequest(
                                    operation,
                                    selector = confirmedSelector,
                                    value = confirmedValue,
                                    confirmationAlreadyGranted = true,
                                    confirmedOrigin = confirmedOrigin,
                                    confirmedUrl = confirmedUrl,
                                    confirmedPageGeneration = confirmedGeneration
                                )
                            )
                            actionResult = result.output
                        }
                    }
                }) { Text("Подтвердить действие") }
            },
            dismissButton = {
                TextButton(onClick = { clearPendingAction() }) { Text("Отмена") }
            }
        )
    }

    confirmationPrompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = { confirmationDecision?.complete(false) },
            title = { Text("Подтверждение действия сценария") },
            text = { Text(prompt) },
            confirmButton = {
                TextButton(onClick = { confirmationDecision?.complete(true) }) { Text("Подтвердить") }
            },
            dismissButton = {
                TextButton(onClick = { confirmationDecision?.complete(false) }) { Text("Отклонить") }
            }
        )
    }

    if (showClearConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearConfirmation = false },
            title = { Text("Очистить браузерную сессию?") },
            text = { Text("Будут удалены cookies, локальное хранилище сайтов и кэш. Возможно, потребуется войти на сайты заново.") },
            confirmButton = {
                TextButton(
                    enabled = !clearingSession,
                    onClick = {
                        clearingSession = true
                        val activeSession = browserSession
                        if (activeSession == null) {
                            error = "Очистка недоступна: изолированный профиль WebView не поддерживается."
                            clearingSession = false
                            showClearConfirmation = false
                        } else {
                            activeSession.clearBrowsingData { clearResult ->
                                browser.post {
                                    // Hide authenticated content and clear the visible form even if
                                    // one storage API failed; report partial clearing honestly.
                                    runCatching { browser.clearCache(true) }
                                    runCatching { browser.clearHistory() }
                                    runCatching { browser.loadUrl("about:blank") }
                                    currentUrl = ""
                                    address = "https://example.com"
                                    pageTitle = if (clearResult.success) {
                                        "Доступные данные профиля очищены"
                                    } else {
                                        "Очистка профиля не завершена"
                                    }
                                    pageText = ""
                                    selector = ""
                                    fillValue = ""
                                    actionResult = null
                                    aiSuggestionMessage = null
                                    pendingAction = null
                                    pendingActionOrigin = null
                                    pendingActionUrl = null
                                    pendingActionGeneration = null
                                    pendingActionSelector = null
                                    pendingActionValue = null
                                    confirmationDecision?.complete(false)
                                    confirmationDecision = null
                                    confirmationPrompt = null
                                    error = if (clearResult.success) null else {
                                        "Очистка выполнена частично. Не удалось очистить: " +
                                            clearResult.failedOperations.joinToString(", ")
                                    }
                                    clearingSession = false
                                    showClearConfirmation = false
                                }
                            }
                        }
                    }
                ) { Text(if (clearingSession) "ОЧИСТКА…" else "Очистить") }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirmation = false }) { Text("Отмена") }
            }
        )
    }
}


private fun secureOrigin(url: String): String? {
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    if (!uri.scheme.equals("https", ignoreCase = true) || uri.host.isNullOrBlank() || uri.userInfo != null) return null
    val host = uri.host.lowercase()
    val port = if (uri.port == -1 || uri.port == 443) "" else ":${uri.port}"
    return "https://$host$port"
}

private fun validateSafeBrowserUrl(url: String): String? {
    if (!isSecureBrowserUrl(url)) return "Browser Manager разрешает только HTTPS: это защищает cookies и учётные данные от передачи по открытому HTTP"
    val syntax = UrlGuard.checkSyntax(url)
    if (!syntax.valid) return syntax.error ?: "Некорректный URL"
    val host = syntax.host ?: return "В URL отсутствует хост"
    return try {
        val addresses = InetAddress.getAllByName(host).toList()
        UrlGuard.checkResolvedAddresses(host, addresses)
    } catch (_: Exception) {
        "Не удалось проверить DNS-адрес"
    }
}

private fun decodeJsString(raw: String?): String {
    // evaluateJavascript returns null when the page-side expression throws
    // (for example, an invalid CSS selector). Never turn that into a success.
    if (raw.isNullOrBlank() || raw == "null") return "ERROR:Страница не вернула результат (проверь CSS-селектор)"
    return try {
        org.json.JSONTokener(raw).nextValue() as? String ?: "ERROR:Неожиданный ответ страницы"
    } catch (_: Exception) {
        "ERROR:Не удалось разобрать ответ страницы"
    }.take(500)
}


private suspend fun executeBrowserRequest(
    browser: WebView,
    request: BrowserActionRequest
): BrowserActionResult = withContext(Dispatchers.Main.immediate) {
    val url = browser.url.orEmpty()
    if (url.isBlank() || url == "about:blank") {
        return@withContext BrowserActionResult(false, "Открой сайт и войди в нужную сессию перед запуском сценария")
    }
    val selector = org.json.JSONObject.quote(request.selector)
    val value = org.json.JSONObject.quote(request.value)
    val limit = request.maxChars.coerceIn(1, 12_000)
    val script = when (request.operation) {
        BrowserOperation.READ_TEXT ->
            "(function(s,n){var e=s?document.querySelector(s):document.body;" +
                "if(!e)return 'ERROR:Элемент не найден';" +
                "return String(e.innerText||e.textContent||'').slice(0,n);})($selector,$limit)"
        BrowserOperation.FILL ->
            "(function(s,v){var e=document.querySelector(s);if(!e)return 'ERROR:Элемент не найден';" +
                "if(!(e instanceof HTMLInputElement||e instanceof HTMLTextAreaElement||e instanceof HTMLSelectElement))" +
                "return 'ERROR:Элемент не является полем ввода';" +
                // Inspect the resolved DOM element, not only the caller-supplied CSS text:
                // CSS escapes and selector variables can otherwise target credential fields.
                "var attrs=[e.type,e.name,e.id,e.autocomplete,e.getAttribute('aria-label'),e.getAttribute('placeholder')];" +
                "var labels=Array.from(e.labels||[]).map(function(l){return l.innerText||l.textContent||''});" +
                "var sensitive=/(password|passwd|passphrase|secret|token|api[_-]?key|authorization|credit.?card|card.?number|cvv|cvc|payment|billing|cardholder|cc[-_]?number|cc[-_]?exp|cc[-_]?csc|one.?time.?code|(^|[^a-z])otp([^a-z]|$)|security[-_ ]?code|(^|[^a-z])pin([^a-z]|$)|ssn|social.?security|bank.?account|iban|routing.?number)/i;" +
                "if((e instanceof HTMLInputElement&&['password','hidden','file'].includes((e.type||'').toLowerCase()))||attrs.some(function(x){return sensitive.test(String(x||''))})||labels.some(function(x){return sensitive.test(x)}))return 'ERROR:Заполнение чувствительного поля заблокировано';" +
                "e.focus();e.value=v;e.dispatchEvent(new Event('input',{bubbles:true}));" +
                "e.dispatchEvent(new Event('change',{bubbles:true}));return 'Поле заполнено';})($selector,$value)"
        BrowserOperation.CLICK ->
            "(function(s){var e=document.querySelector(s);if(!e)return 'ERROR:Элемент не найден';" +
                "e.click();return 'Нажатие выполнено';})($selector)"
        BrowserOperation.SUBMIT ->
            "(function(s){var e=document.querySelector(s);if(!e)return 'ERROR:Форма не найдена';" +
                "if(!(e instanceof HTMLFormElement))return 'ERROR:Селектор не указывает на форму';" +
                "e.requestSubmit();return 'Отправка формы запрошена';})($selector)"
    }
    suspendCancellableCoroutine { continuation ->
        try {
            browser.evaluateJavascript(script) { raw ->
                if (continuation.isActive) {
                    val output = decodeJsString(raw)
                    val success = output.isNotBlank() && output != "null" && !output.startsWith("ERROR:")
                    val clean = if (output.startsWith("ERROR:")) output.removePrefix("ERROR:") else output
                    continuation.resume(BrowserActionResult(success, clean.take(12_000)))
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            if (continuation.isActive) continuation.resume(BrowserActionResult(false, "Не удалось выполнить действие в браузере"))
        }
    }
}
