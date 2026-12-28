package com.minis.aiautomationhub.script

import org.junit.jupiter.api.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BrowserDetectionTest {

    @Test
    fun `detectCaptcha identifies CAPTCHA keywords`() {
        val pageWithCaptcha = "Please complete the reCAPTCHA to verify you are human"
        val pageWithoutCaptcha = "Welcome to our website"

        assertTrue(BrowserDetection.detectCaptcha(pageWithCaptcha))
        assertFalse(BrowserDetection.detectCaptcha(pageWithoutCaptcha))
    }

    @Test
    fun `detectMFA identifies MFA keywords`() {
        val pageWithMFA = "Enter your 2FA code to continue"
        val pageWithoutMFA = "Please log in with your password"

        assertTrue(BrowserDetection.detectMFA(pageWithMFA))
        assertFalse(BrowserDetection.detectMFA(pageWithoutMFA))
    }

    @Test
    fun `detectPasswordReEntry identifies password prompts`() {
        val pageWithPassword = "Please re-enter your password to continue"
        val pageWithoutPassword = "Your session is active"

        assertTrue(BrowserDetection.detectPasswordReEntry(pageWithPassword))
        assertFalse(BrowserDetection.detectPasswordReEntry(pageWithoutPassword))
    }

    @Test
    fun `detectAccountRecovery identifies recovery patterns`() {
        val pageWithRecovery = "Forgot your password? Reset your account"
        val pageWithoutRecovery = "Welcome to the dashboard"

        assertTrue(BrowserDetection.detectAccountRecovery(pageWithRecovery))
        assertFalse(BrowserDetection.detectAccountRecovery(pageWithoutRecovery))
    }

    @Test
    fun `detectHumanIntervention returns description`() {
        val captchaPage = "Verify you are human with reCAPTCHA"
        val mfaPage = "Enter your SMS code for two-factor authentication"
        val normalPage = "Welcome to our homepage"

        assertNotNull(BrowserDetection.detectHumanIntervention(captchaPage))
        assertNotNull(BrowserDetection.detectHumanIntervention(mfaPage))
        assertNull(BrowserDetection.detectHumanIntervention(normalPage))
    }

    @Test
    fun `detectionConfidence calculates appropriately`() {
        val captchaText = "reCAPTCHA verification required"
        val mfaText = "Enter your 2FA code"
        val passwordText = "Please re-enter your password"

        val captchaConf = BrowserDetection.detectionConfidence("CAPTCHA challenge", captchaText)
        val mfaConf = BrowserDetection.detectionConfidence("MFA / Two-factor authentication", mfaText)
        val passwordConf = BrowserDetection.detectionConfidence("Password re-entry required", passwordText)

        // MFA should have high confidence
        assertTrue(mfaConf > 0.8f)
        // CAPTCHA and password should also be high
        assertTrue(captchaConf > 0.5f)
        assertTrue(passwordConf > 0.5f)
    }
}
