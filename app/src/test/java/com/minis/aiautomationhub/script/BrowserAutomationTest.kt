package com.minis.aiautomationhub.script

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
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

}
