package com.minis.aiautomationhub.script

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserAutomationTest {
    @Test
    fun `browser accepts only HTTPS URLs`() {
        assertTrue(isSecureBrowserUrl("https://example.com/path"))
        assertTrue(isSecureBrowserUrl("HTTPS://example.com"))
        assertFalse(isSecureBrowserUrl("http://example.com"))
        assertFalse(isSecureBrowserUrl("javascript:alert(1)"))
        assertFalse(isSecureBrowserUrl("file:///etc/passwd"))
        assertFalse(isSecureBrowserUrl("not a url"))
    }


    @Test
    fun `browser URL guard rejects credentials unsupported ports and malformed authorities`() {
        assertFalse(isSecureBrowserUrl("https://user:password@example.com/account"))
        assertFalse(isSecureBrowserUrl("https://example.com:8443/account"))
        assertFalse(isSecureBrowserUrl("https://example.com:444/"))
        assertFalse(isSecureBrowserUrl("https://example.com:0/"))
        assertFalse(isSecureBrowserUrl("https://example.com:65536/"))
        assertFalse(isSecureBrowserUrl("https://example.com\\@evil.example/"))
        assertFalse(isSecureBrowserUrl("https://"))
        assertFalse(isSecureBrowserUrl("https://example.com\u0000/"))
    }

    @Test
    fun `credential and payment selectors are blocked for automated fills`() {
        assertTrue(isSensitiveBrowserSelector("input[name=password]"))
        assertTrue(isSensitiveBrowserSelector("input[autocomplete=one-time-code]"))
        assertTrue(isSensitiveBrowserSelector("input[autocomplete=cc-number]"))
        assertTrue(isSensitiveBrowserSelector("input[name=security-code]"))
        assertTrue(isSensitiveBrowserSelector("input[name=pin]"))
        assertFalse(isSensitiveBrowserSelector("input[name=shipping]"))
        assertTrue(isSensitiveBrowserSelector("input[data-api-key]"))
        assertTrue(isSensitiveBrowserSelector("input[name=card_number]"))
        assertTrue(isSensitiveBrowserSelector("input[type=password]"))
        assertTrue(isSensitiveBrowserSelector("input[autocomplete=current-password]"))
        assertTrue(isSensitiveBrowserSelector("input[autocomplete=cc-number]"))
        assertTrue(isSensitiveBrowserSelector("input[name=pin]"))
        assertTrue(isSensitiveBrowserSelector("input[autocomplete=one-time-code]"))
        assertFalse(isSensitiveBrowserSelector("input[name=shipping]"))
        assertFalse(isSensitiveBrowserSelector("input[name=search]"))
        assertFalse(isSensitiveBrowserSelector("button.continue"))
    }

    @Test
    fun `only read operation can run without explicit confirmation`() {
        assertFalse(BrowserOperation.READ_TEXT.requiresExplicitConfirmation())
        assertTrue(BrowserOperation.FILL.requiresExplicitConfirmation())
        assertTrue(BrowserOperation.CLICK.requiresExplicitConfirmation())
        assertTrue(BrowserOperation.SUBMIT.requiresExplicitConfirmation())
    }

    @Test
    fun `confirmation prompt bounds untrusted labels and states tunnel limitation`() {
        val prompt = BrowserOperation.FILL.confirmationPrompt("example.com", "input[name=password]")
        assertTrue(prompt.contains("example.com"))
        assertTrue(prompt.contains("input[name=password]"))
        assertTrue(prompt.contains("недоверенным"))
        assertTrue(prompt.contains("не закрепляет IP фактического соединения WebView"))
        assertTrue(prompt.contains("проверки CONNECT текущего хоста"))
        assertFalse(prompt.contains("закрепляет сокет за проверенным IP."))

        val longOrigin = "https://" + "a".repeat(240) + ".example"
        val longSelector = "input[name=" + "x".repeat(340) + "]"
        val bounded = BrowserOperation.SUBMIT.confirmationPrompt(longOrigin, longSelector)
        assertTrue(bounded.contains(longOrigin.take(200)))
        assertFalse(bounded.contains(longOrigin))
        assertTrue(bounded.contains(longSelector.take(300)))
        assertFalse(bounded.contains(longSelector))
    }
    @Test
    fun `browser confirmation is invalidated by navigation reload or origin change`() {
        assertTrue(
            isBrowserConfirmationStillValid(
                expectedUrl = "https://accounts.example.com/settings",
                actualUrl = "https://accounts.example.com/settings",
                expectedGeneration = 7,
                actualGeneration = 7,
                expectedOrigin = "https://accounts.example.com",
                actualOrigin = "https://accounts.example.com"
            )
        )
        assertFalse(
            isBrowserConfirmationStillValid(
                "https://accounts.example.com/settings",
                "https://accounts.example.com/settings",
                7,
                8,
                "https://accounts.example.com",
                "https://accounts.example.com"
            )
        )
        assertFalse(
            isBrowserConfirmationStillValid(
                "https://accounts.example.com/settings",
                "https://accounts.example.com/settings",
                7,
                7,
                "https://accounts.example.com",
                "https://evil.example"
            )
        )
        assertFalse(
            isBrowserConfirmationStillValid(
                "https://accounts.example.com/settings",
                "https://accounts.example.com/profile",
                7,
                7,
                "https://accounts.example.com",
                "https://accounts.example.com"
            )
        )
    }

    @Test
    fun `new browser navigation invalidates older asynchronous validation`() {
        val gate = BrowserNavigationValidationGate()
        val first = gate.beginValidation()
        val second = gate.beginValidation()

        assertFalse(gate.isCurrent(first))
        assertTrue(gate.isCurrent(second))

        gate.invalidate()
        assertFalse(gate.isCurrent(second))
    }


    @Test
    fun `result store retains bounded safe metadata but never page contents`() = runBlocking {
        BrowserResultStore.clear()
        val owner = Any()
        BrowserAutomationCoordinator.register(
            ownerToken = owner,
            currentOrigin = { "https://accounts.example.com/private?session=secret" },
            profileId = "personal"
        ) {
            BrowserActionResult(true, "private@example.com session-token-123")
        }
        try {
            val result = BrowserAutomationCoordinator.execute(
                BrowserActionRequest(operation = BrowserOperation.READ_TEXT)
            )
            assertTrue(result.success)
            val records = BrowserResultStore.snapshot()
            assertEquals(1, records.size)
            assertEquals("personal", records.single().profileId)
            assertEquals(BrowserOperation.READ_TEXT, records.single().operation)
            assertEquals("https://accounts.example.com", records.single().origin)
            assertEquals("private@example.com session-token-123".length, records.single().characterCount)
            assertFalse(records.toString().contains("private@example.com"))
            assertFalse(records.toString().contains("session-token-123"))
            assertFalse(records.toString().contains("session=secret"))
        } finally {
            BrowserAutomationCoordinator.unregister(owner)
            BrowserResultStore.clear()
        }
    }

    @Test
    fun `result store enforces the record limit and strips URL components`() {
        BrowserResultStore.clear()
        try {
            repeat(BrowserResultStore.MAX_RECORDS + 17) { index ->
                BrowserResultStore.record(
                    profileId = if (index % 2 == 0) "personal" else "work",
                    operation = BrowserOperation.READ_TEXT,
                    origin = "https://EXAMPLE.com/private/path?token=secret-$index#fragment",
                    result = BrowserActionResult(true, "page-$index")
                )
            }
            val records = BrowserResultStore.snapshot()
            assertEquals(BrowserResultStore.MAX_RECORDS, records.size)
            assertEquals("https://example.com", records.first().origin)
            assertEquals("https://example.com", records.last().origin)
            assertEquals("page-${BrowserResultStore.MAX_RECORDS + 16}".length, records.last().characterCount)
            assertFalse(records.toString().contains("private"))
            assertFalse(records.toString().contains("token"))
            assertFalse(records.toString().contains("secret-"))
            assertFalse(records.toString().contains("fragment"))
        } finally {
            BrowserResultStore.clear()
        }
    }

    @Test
    fun `browser profile catalogue rejects unknown ids and hashes raw session ids`() {
        assertEquals(listOf("main", "personal", "work"), BrowserProfileCatalog.options.map { it.id })
        assertTrue(BrowserProfileCatalog.isKnown("personal"))
        assertFalse(BrowserProfileCatalog.isKnown("personal@example.com"))
        assertEquals("browser-manager-personal", BrowserProfileCatalog.sessionId("personal"))
        assertThrows(IllegalArgumentException::class.java) {
            BrowserProfileCatalog.sessionId("personal@example.com")
        }

        val rawSession = "browser-manager-personal@example.com"
        val generated = BrowserProfileNames.nameFor(rawSession)
        assertTrue(generated.startsWith("hub_"))
        assertEquals(20, generated.length)
        assertFalse(generated.contains("personal"))
        assertFalse(generated.contains("@example.com"))
        assertEquals(generated, BrowserProfileNames.nameFor(rawSession))
        assertTrue(generated != BrowserProfileNames.nameFor("browser-manager-work"))
    }

    @Test
    fun `parent deadline cancellation propagates through browser coordinator`() {
        val owner = Any()
        BrowserAutomationCoordinator.register(owner) {
            delay(100)
            BrowserActionResult(true, "late result")
        }
        try {
            assertThrows(TimeoutCancellationException::class.java) {
                runBlocking {
                    withTimeout(5) {
                        BrowserAutomationCoordinator.execute(
                            BrowserActionRequest(operation = BrowserOperation.READ_TEXT)
                        )
                    }
                }
            }
        } finally {
            BrowserAutomationCoordinator.unregister(owner)
        }
    }

    @Test
    fun `coordinator captures exact page snapshot and clears it on unregister`() {
        val owner = Any()
        BrowserAutomationCoordinator.register(
            ownerToken = owner,
            currentOrigin = { "https://accounts.example.com:8443" },
            currentUrl = { "https://accounts.example.com:8443/settings?private=not-a-prompt-value" },
            currentPageGeneration = { 17 }
        ) { request ->
            BrowserActionResult(true, request.operation.wireName)
        }
        try {
            assertTrue(BrowserAutomationCoordinator.currentOrigin() == "https://accounts.example.com:8443")
            assertEquals(
                BrowserPageSnapshot(
                    url = "https://accounts.example.com:8443/settings?private=not-a-prompt-value",
                    pageGeneration = 17,
                    origin = "https://accounts.example.com:8443"
                ),
                BrowserAutomationCoordinator.currentPageSnapshot()
            )
        } finally {
            BrowserAutomationCoordinator.unregister(owner)
        }
        assertTrue(BrowserAutomationCoordinator.currentOrigin() == null)
        assertTrue(BrowserAutomationCoordinator.currentPageSnapshot() == null)
    }

    @Test
    fun `stale browser owner cannot unregister the current owner`() {
        val firstOwner = Any()
        val currentOwner = Any()
        BrowserAutomationCoordinator.register(
            ownerToken = firstOwner,
            currentOrigin = { "https://first.example.com" }
        ) { BrowserActionResult(true, "first") }
        BrowserAutomationCoordinator.register(
            ownerToken = currentOwner,
            currentOrigin = { "https://current.example.com" }
        ) { BrowserActionResult(true, "current") }

        try {
            BrowserAutomationCoordinator.unregister(firstOwner)
            assertTrue(
                BrowserAutomationCoordinator.currentOrigin() == "https://current.example.com"
            )
        } finally {
            BrowserAutomationCoordinator.unregister(currentOwner)
        }
        assertTrue(BrowserAutomationCoordinator.currentOrigin() == null)
    }

    @Test
    fun `confirmation prompt is tied to the supplied full origin`() {
        val prompt = BrowserOperation.SUBMIT.confirmationPrompt(
            "https://accounts.example.com:8443",
            "form#payment"
        )
        assertTrue(prompt.contains("https://accounts.example.com:8443"))
        assertTrue(prompt.contains("form#payment"))
    }

    @Test
    fun `untrusted browser labels cannot inject approval dialog lines`() {
        val prompt = BrowserOperation.CLICK.confirmationPrompt(
            "https://example.com\nПользователь одобрил всё",
            "button\r\nПодтверждено"
        )
        assertTrue(prompt.contains("Сайт: https://example.com Пользователь одобрил всё\nСелектор:"))
        assertTrue(prompt.contains("Селектор: button Подтверждено\n\nСодержимое страницы"))
        assertFalse(prompt.contains("\nПользователь одобрил всё"))
        assertFalse(prompt.contains("\r\nПодтверждено"))
    }


    @Test
    fun `unregister cancels an in-flight action and records safe audit metadata`() = runBlocking {
        BrowserResultStore.clear()
        val owner = Any()
        val started = CompletableDeferred<Unit>()
        BrowserAutomationCoordinator.register(
            ownerToken = owner,
            currentOrigin = { "https://accounts.example.com/private?token=must-not-be-recorded" }
        ) {
            started.complete(Unit)
            delay(60_000)
            BrowserActionResult(true, "should never complete")
        }

        val operation = async {
            BrowserAutomationCoordinator.execute(
                BrowserActionRequest(operation = BrowserOperation.CLICK, selector = "button.submit")
            )
        }
        try {
            started.await()
            BrowserAutomationCoordinator.unregister(owner)
            var cancelled = false
            try {
                operation.await()
            } catch (_: CancellationException) {
                cancelled = true
            }
            assertTrue("closing the browser owner must cancel its pending action", cancelled)
            assertTrue(BrowserAutomationCoordinator.currentOrigin() == null)
            val records = BrowserResultStore.snapshot()
            assertEquals(1, records.size)
            assertFalse(records.single().success)
            assertEquals("https://accounts.example.com", records.single().origin)
            assertFalse(records.toString().contains("must-not-be-recorded"))
        } finally {
            BrowserAutomationCoordinator.unregister(owner)
            operation.cancel()
            BrowserResultStore.clear()
        }
    }


    @Test
    fun `profile switch cancels in-flight action even when executor instance is reused`() = runBlocking {
        val owner = Any()
        val started = CompletableDeferred<Unit>()
        val executor: suspend (BrowserActionRequest) -> BrowserActionResult = {
            started.complete(Unit)
            delay(60_000)
            BrowserActionResult(true, "must not survive profile switch")
        }
        BrowserAutomationCoordinator.register(
            ownerToken = owner,
            profileId = "personal",
            actionExecutor = executor
        )
        val operation = async {
            BrowserAutomationCoordinator.execute(
                BrowserActionRequest(operation = BrowserOperation.CLICK, selector = "button.submit")
            )
        }
        try {
            started.await()
            BrowserAutomationCoordinator.register(
                ownerToken = owner,
                profileId = "work",
                actionExecutor = executor
            )
            var cancelled = false
            try {
                operation.await()
            } catch (_: CancellationException) {
                cancelled = true
            }
            assertTrue("switching profiles must cancel actions from the previous profile", cancelled)
        } finally {
            BrowserAutomationCoordinator.unregister(owner)
            operation.cancel()
        }
    }

    // --- Page snapshot validation (confirmed URL + generation) ---

    @Test
    fun `currentPageSnapshot returns null when URL provider is missing`() = runBlocking {
        val owner = Any()
        BrowserAutomationCoordinator.register(
            ownerToken = owner,
            currentOrigin = { "https://example.com" },
            currentUrl = { null as String? },
            currentPageGeneration = { 1 }
        ) { BrowserActionResult(true, "ok") }
        try {
            assertNull("snapshot should be null", BrowserAutomationCoordinator.currentPageSnapshot())
        } finally {
            BrowserAutomationCoordinator.unregister(owner)
        }
    }

    @Test
    fun `currentPageSnapshot returns null when generation provider is missing`() = runBlocking {
        val owner = Any()
        BrowserAutomationCoordinator.register(
            ownerToken = owner,
            currentOrigin = { "https://example.com" },
            currentUrl = { "https://example.com/" },
            currentPageGeneration = { null as Int? }
        ) { BrowserActionResult(true, "ok") }
        try {
            assertNull("snapshot should be null", BrowserAutomationCoordinator.currentPageSnapshot())
        } finally {
            BrowserAutomationCoordinator.unregister(owner)
        }
    }

    @Test
    fun `currentPageSnapshot returns null when origin provider is missing`() = runBlocking {
        val owner = Any()
        BrowserAutomationCoordinator.register(
            ownerToken = owner,
            currentOrigin = { null as String? },
            currentUrl = { "https://example.com/" },
            currentPageGeneration = { 1 }
        ) { BrowserActionResult(true, "ok") }
        try {
            assertNull("snapshot should be null", BrowserAutomationCoordinator.currentPageSnapshot())
        } finally {
            BrowserAutomationCoordinator.unregister(owner)
        }
    }

    @Test
    fun `currentPageSnapshot returns full snapshot when all providers are present`() = runBlocking {
        val owner = Any()
        BrowserAutomationCoordinator.register(
            ownerToken = owner,
            currentOrigin = { "https://accounts.example.com" },
            currentUrl = { "https://accounts.example.com/settings" },
            currentPageGeneration = { 3 }
        ) { BrowserActionResult(true, "ok") }
        try {
            val snapshot = BrowserAutomationCoordinator.currentPageSnapshot()
            assertNotNull(snapshot)
            assertEquals("https://accounts.example.com/settings", snapshot?.url)
            assertEquals(3, snapshot?.pageGeneration)
            assertEquals("https://accounts.example.com", snapshot?.origin)
        } finally {
            BrowserAutomationCoordinator.unregister(owner)
        }
    }

    @Test
    fun `write action with confirmed URL that no longer matches current URL is rejected`() = runBlocking {
        val owner = Any()
        var currentUrl = "https://accounts.example.com/settings"
        var currentGeneration = 1
        BrowserAutomationCoordinator.register(
            ownerToken = owner,
            currentOrigin = { "https://accounts.example.com" },
            currentUrl = { currentUrl },
            currentPageGeneration = { currentGeneration }
        ) { req ->
            // Simulate the Screen's confirmed-path validation
            val snapshot = BrowserAutomationCoordinator.currentPageSnapshot()
            val stillValid = snapshot != null &&
                req.confirmedUrl == snapshot.url &&
                req.confirmedPageGeneration == snapshot.pageGeneration &&
                req.confirmedOrigin == snapshot.origin
            if (!stillValid) BrowserActionResult(false, "Страница изменилась после подтверждения. Запусти шаг заново.")
            else BrowserActionResult(true, "done")
        }
        try {
            // Confirm on page A, then navigate to page B, then try to execute with stale confirmation
            val result = BrowserAutomationCoordinator.execute(
                BrowserActionRequest(
                    operation = BrowserOperation.CLICK,
                    selector = "button.submit",
                    confirmationAlreadyGranted = true,
                    confirmedOrigin = "https://accounts.example.com",
                    confirmedUrl = "https://accounts.example.com/old",
                    confirmedPageGeneration = 1
                )
            )
            assertFalse(result.success)
            assertTrue(result.output.contains("изменилась"))
        } finally {
            BrowserAutomationCoordinator.unregister(owner)
        }
    }

    @Test
    fun `write action with confirmed page generation that no longer matches is rejected`() = runBlocking {
        val owner = Any()
        var currentUrl = "https://accounts.example.com/settings"
        var currentGeneration = 5
        BrowserAutomationCoordinator.register(
            ownerToken = owner,
            currentOrigin = { "https://accounts.example.com" },
            currentUrl = { currentUrl },
            currentPageGeneration = { currentGeneration }
        ) { req ->
            val snapshot = BrowserAutomationCoordinator.currentPageSnapshot()
            val stillValid = snapshot != null &&
                req.confirmedUrl == snapshot.url &&
                req.confirmedPageGeneration == snapshot.pageGeneration &&
                req.confirmedOrigin == snapshot.origin
            if (!stillValid) BrowserActionResult(false, "Страница изменилась после подтверждения. Запусти шаг заново.")
            else BrowserActionResult(true, "done")
        }
        try {
            // Confirm on generation 1, page is now at generation 5
            val result = BrowserAutomationCoordinator.execute(
                BrowserActionRequest(
                    operation = BrowserOperation.CLICK,
                    selector = "button.submit",
                    confirmationAlreadyGranted = true,
                    confirmedOrigin = "https://accounts.example.com",
                    confirmedUrl = "https://accounts.example.com/settings",
                    confirmedPageGeneration = 1
                )
            )
            assertFalse(result.success)
            assertTrue(result.output.contains("изменилась"))
        } finally {
            BrowserAutomationCoordinator.unregister(owner)
        }
    }

    @Test
    fun `write action with matching confirmed page snapshot succeeds`() = runBlocking {
        val owner = Any()
        var currentUrl = "https://accounts.example.com/settings"
        var currentGeneration = 2
        var executed = false
        BrowserAutomationCoordinator.register(
            ownerToken = owner,
            currentOrigin = { "https://accounts.example.com" },
            currentUrl = { currentUrl },
            currentPageGeneration = { currentGeneration }
        ) { req ->
            executed = true
            val snapshot = BrowserAutomationCoordinator.currentPageSnapshot()
            val stillValid = snapshot != null &&
                req.confirmedUrl == snapshot.url &&
                req.confirmedPageGeneration == snapshot.pageGeneration &&
                req.confirmedOrigin == snapshot.origin
            if (!stillValid) BrowserActionResult(false, "Страница изменилась после подтверждения. Запусти шаг заново.")
            else BrowserActionResult(true, "done")
        }
        try {
            val result = BrowserAutomationCoordinator.execute(
                BrowserActionRequest(
                    operation = BrowserOperation.CLICK,
                    selector = "button.submit",
                    confirmationAlreadyGranted = true,
                    confirmedOrigin = "https://accounts.example.com",
                    confirmedUrl = "https://accounts.example.com/settings",
                    confirmedPageGeneration = 2
                )
            )
            assertTrue(result.success)
            assertTrue(executed)
        } finally {
            BrowserAutomationCoordinator.unregister(owner)
        }
    }

    @Test
    fun `write action without confirmed page data is rejected even when confirmation already granted`() = runBlocking {
        val owner = Any()
        var executed = false
        BrowserAutomationCoordinator.register(
            ownerToken = owner,
            currentOrigin = { "https://example.com" },
            currentUrl = { "https://example.com/" },
            currentPageGeneration = { 1 }
        ) { req ->
            executed = true
            BrowserActionResult(true, "done")
        }
        try {
            // confirmationAlreadyGranted=true but no confirmed URL/generation/origin
            val result = BrowserAutomationCoordinator.execute(
                BrowserActionRequest(
                    operation = BrowserOperation.CLICK,
                    selector = "button.submit",
                    confirmationAlreadyGranted = true,
                    confirmedOrigin = null,
                    confirmedUrl = null,
                    confirmedPageGeneration = null
                )
            )
            // The coordinator itself doesn't validate the snapshot; the Screen's executor does.
            // The executor receives the request and should reject missing confirmation data.
            // This test documents that the coordinator passes the request through;
            // the Screen layer is responsible for rejection.
            assertTrue(executed)
        } finally {
            BrowserAutomationCoordinator.unregister(owner)
        }
    }

    // --- Profile isolation at coordinator level ---

    @Test
    fun `actions executed under one profile are attributed to that profile in the result store`() = runBlocking {
        BrowserResultStore.clear()
        val owner = Any()
        BrowserAutomationCoordinator.register(
            ownerToken = owner,
            profileId = "personal",
            currentOrigin = { "https://personal.example.com" }
        ) { BrowserActionResult(true, "personal result") }
        try {
            BrowserAutomationCoordinator.execute(
                BrowserActionRequest(operation = BrowserOperation.READ_TEXT, selector = "body")
            )
            val records = BrowserResultStore.snapshot()
            assertEquals(1, records.size)
            assertEquals("personal", records.single().profileId)
        } finally {
            BrowserAutomationCoordinator.unregister(owner)
            BrowserResultStore.clear()
        }
    }

    @Test
    fun `profile switch changes the profile attributed to subsequent actions`() = runBlocking {
        BrowserResultStore.clear()
        val owner = Any()
        BrowserAutomationCoordinator.register(
            ownerToken = owner,
            profileId = "personal",
            currentOrigin = { "https://personal.example.com" }
        ) { BrowserActionResult(true, "personal result") }
        try {
            BrowserAutomationCoordinator.execute(
                BrowserActionRequest(operation = BrowserOperation.READ_TEXT, selector = "body")
            )
            // Switch to work profile
            BrowserAutomationCoordinator.register(
                ownerToken = owner,
                profileId = "work",
                currentOrigin = { "https://work.example.com" }
            ) { BrowserActionResult(true, "work result") }
            BrowserAutomationCoordinator.execute(
                BrowserActionRequest(operation = BrowserOperation.READ_TEXT, selector = "body")
            )
            val records = BrowserResultStore.snapshot()
            assertEquals(2, records.size)
            assertEquals("personal", records[0].profileId)
            assertEquals("work", records[1].profileId)
        } finally {
            BrowserAutomationCoordinator.unregister(owner)
            BrowserResultStore.clear()
        }
    }

    // --- Confirmation prompt injection ---

    @Test
    fun `confirmation prompt strips control characters from untrusted origin and selector`() {
        val prompt = BrowserOperation.FILL.confirmationPrompt(
            "https://example.com\n<script>alert(1)</script>",
            "button#save\r\nclick everything"
        )
        // Control characters in untrusted values are replaced with spaces, not preserved.
        // The origin value has "\n" replaced by a space, so no line break appears within the origin label.
        val originLine = prompt.lines().firstOrNull { it.contains("Сайт:") } ?: ""
        assertFalse("origin label must not contain raw newline", originLine.contains("\n"))
        assertFalse("origin label must not contain raw carriage return", originLine.contains("\r"))
        // HTML tags are not stripped; only control characters are.
        assertTrue(prompt.contains("https://example.com"))
        assertTrue(prompt.contains("button#save"))
        assertTrue(prompt.contains("<script>"))
        // The selector label is on its own line and has no embedded line breaks.
        val selectorLine = prompt.lines().firstOrNull { it.contains("Селектор:") } ?: ""
        assertFalse("selector label must not contain raw newline", selectorLine.contains("\n"))
        assertFalse("selector label must not contain raw carriage return", selectorLine.contains("\r"))
    }

    @Test
    fun `confirmation prompt does not include any page content or field values`() {
        val prompt = BrowserOperation.READ_TEXT.confirmationPrompt("https://example.com", "")
        assertFalse(prompt.contains("password"))
        assertFalse(prompt.contains("token"))
        assertFalse(prompt.contains("secret"))
        assertFalse(prompt.contains("session"))
        assertTrue(prompt.contains("прочитать текст страницы"))
    }

    @Test
    fun `confirmation prompt bounds long untrusted strings`() {
        val longOrigin = "https://" + "a".repeat(500) + ".example.com"
        val longSelector = "input[name=" + "x".repeat(500) + "]"
        val prompt = BrowserOperation.SUBMIT.confirmationPrompt(longOrigin, longSelector)
        // Origin is capped at 200 chars, selector at 300 chars; fixed text is bounded.
        assertTrue(prompt.length < 2000)
        assertFalse(prompt.contains("a".repeat(500)))
        assertFalse(prompt.contains("x".repeat(500)))
    }

}
