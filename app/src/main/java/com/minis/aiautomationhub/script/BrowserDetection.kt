package com.minis.aiautomationhub.script

import kotlin.math.max
import kotlin.math.min

/**
 * Detection of human-intervention-required checks within browser content.
 * Analyzes page text for known CAPTCHA patterns, MFA prompts, password re-entry pages.
 * All analysis is based on reading page text (which is marked UNTRUSTED per security model).
 * The agent never acts on these detections without explicit user confirmation.
 */
object BrowserDetection {

    /** CAPTCHA-related keywords detectable in page content */
    private val captchaKeywords = listOf(
        "captcha", "reCAPTCHA", "cloudflare", "verify you are human",
        "robot", "not a robot", "challenge", "are you a human",
        "human verification", "human verification page", "confirm you are not a bot"
    ).map { it.lowercase() }

    /** MFA / Two-factor authentication keywords */
    private val mfaKeywords = listOf(
        "two-factor", "2-factor", "2fa", "sms code", "authenticator",
        "confirm your identity", "secondary authentication", "verify your device"
    ).map { it.lowercase() }

    /** Password re-entry / login renewal keywords */
    private val passwordKeywords = listOf(
        "password", "sign in", "log in", "re-enter your password",
        "password expired", "session expired", "login again"
    ).map { it.lowercase() }

    /** Account recovery keywords */
    private val recoveryKeywords = listOf(
        "recover account", "reset password", "account recovery",
        "forgot password", "verify your identity"
    ).map { it.lowercase() }

    /**
     * Detect if page content indicates a CAPTCHA challenge.
     * @param pageText the text content of the current page (marked UNTRUSTED)
     * @return true if CAPTCHA patterns found
     */
    fun detectCaptcha(pageText: String): Boolean {
        val lower = pageText.lowercase()
        return captchaKeywords.any { lower.contains(it) }
    }

    /**
     * Detect if page content indicates MFA/2FA prompt.
     * @param pageText the text content of the current page
     * @return true if MFA patterns found
     */
    fun detectMFA(pageText: String): Boolean {
        val lower = pageText.lowercase()
        return mfaKeywords.any { lower.contains(it) }
    }

    /**
     * Detect if page content indicates password re-entry requirement.
     * @param pageText the text content of the current page
     * @return true if password patterns found
     */
    fun detectPasswordReEntry(pageText: String): Boolean {
        val lower = pageText.lowercase()
        return passwordKeywords.any { lower.contains(it) }
    }

    /**
     * Detect if page content indicates account recovery flow.
     * @param pageText the text content of the current page
     * @return true if recovery patterns found
     */
    fun detectAccountRecovery(pageText: String): Boolean {
        val lower = pageText.lowercase()
        return recoveryKeywords.any { lower.contains(it) }
    }

    /**
     * Comprehensive detection of all human-intervention patterns.
     * Returns a description of what requires user action.
     * @param pageText the text content of the current page
     * @return description string or empty if no patterns detected
     */
    fun detectHumanIntervention(pageText: String): String? {
        if (detectCaptcha(pageText)) return "CAPTCHA challenge"
        if (detectMFA(pageText)) return "MFA / Two-factor authentication"
        if (detectPasswordReEntry(pageText)) return "Password re-entry required"
        if (detectAccountRecovery(pageText)) return "Account recovery flow"
        return null
    }

    /**
     * Estimate confidence that a detection is real (not false positive).
     * Lower confidence for common words that might appear in normal content.
     */
    fun detectionConfidence(detected: String, pageContext: String): Float {
        val lower = pageContext.lowercase()
        return when (detected) {
            "CAPTCHA challenge" -> if (lower.contains("re") || lower.contains("verify")) 0.7f else 0.9f
            "MFA / Two-factor authentication" -> 0.95f
            "Password re-entry required" -> if (lower.contains("session") || lower.contains("expired")) 0.8f else 0.9f
            "Account recovery flow" -> 0.9f
            else -> 0.5f
        }
    }
}
