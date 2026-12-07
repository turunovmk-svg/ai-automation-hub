package com.minis.aiautomationhub.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccountTimestampTest {
    @Test
    fun parsesUtcTimestampsWithOptionalFractionalSeconds() {
        assertEquals(0L, parseUtcTimestamp("1970-01-01T00:00:00Z"))
        assertEquals(123L, parseUtcTimestamp("1970-01-01T00:00:00.123Z"))
        assertEquals(123L, parseUtcTimestamp("1970-01-01T00:00:00.123456Z"))
        assertEquals(1L, parseUtcTimestamp("1970-01-01T00:00:00.001Z"))
    }

    @Test
    fun rejectsMalformedUtcTimestamps() {
        assertNull(parseUtcTimestamp("not-a-timestamp"))
        assertNull(parseUtcTimestamp("2026-99-99T00:00:00Z"))
        assertNull(parseUtcTimestamp("2026-12-07T00:00:00"))
    }
}
