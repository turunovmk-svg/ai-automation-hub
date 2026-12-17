package com.minis.aiautomationhub.integration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OAuthTokenFreshnessTest {
    @Test
    fun missingOrInvalidExpiryIsNeverTreatedAsFresh() {
        assertFalse(isAccessTokenFresh(null, 1_000_000L))
        assertFalse(isAccessTokenFresh(Long.MIN_VALUE, 1_000_000L))
        assertFalse(isAccessTokenFresh(1_000_000L, -1L))
    }

    @Test
    fun tokenMustHaveMoreThanOneMinuteRemaining() {
        assertFalse(isAccessTokenFresh(1_060_000L, 1_000_000L))
        assertFalse(isAccessTokenFresh(999_999L, 1_000_000L))
        assertTrue(isAccessTokenFresh(1_060_001L, 1_000_000L))
    }

    @Test
    fun farFutureExpiryDoesNotOverflow() {
        assertTrue(isAccessTokenFresh(Long.MAX_VALUE, 1_000_000L))
    }

    @Test
    fun missingNonPositiveAndOverflowingLifetimesHaveNoExpiry() {
        assertEquals(null, tokenExpiryTimestamp(1_000L, 0L))
        assertEquals(null, tokenExpiryTimestamp(1_000L, -1L))
        assertEquals(null, tokenExpiryTimestamp(-1L, 60L))
        assertEquals(null, tokenExpiryTimestamp(1_000L, Long.MAX_VALUE))
    }

    @Test
    fun convertsValidLifetimeToAbsoluteExpiry() {
        assertEquals(61_000L, tokenExpiryTimestamp(1_000L, 60L))
    }

}
