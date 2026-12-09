package com.minis.aiautomationhub.integration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class XOAuthManagerTest {
    @Test
    fun pkceChallengeMatchesRfc7636S256Vector() {
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            xPkceChallenge(verifier)
        )
    }

    @Test
    fun stateComparisonRejectsBlankAndMismatchedValues() {
        assertTrue(xStateMatches("random-state", "random-state"))
        assertFalse(xStateMatches("", ""))
        assertFalse(xStateMatches("expected", "other"))
    }

    @Test
    fun clientIdAndPostTextHaveExplicitBounds() {
        assertTrue(isValidXClientId("abcDEF_123-xyz"))
        assertFalse(isValidXClientId("short"))
        assertTrue(isValidXPostText("Hello 👋"))
        assertFalse(isValidXPostText("   "))
        assertFalse(isValidXPostText("x".repeat(281)))
    }
}
