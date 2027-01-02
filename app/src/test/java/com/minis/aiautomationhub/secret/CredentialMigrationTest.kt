package com.minis.aiautomationhub.secret

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Credential migration discovery tests against Android's real SharedPreferences API. */
@RunWith(RobolectricTestRunner::class)
class CredentialMigrationTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("aiah_legacy_secrets", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun findsOnlyLegacySecretNamesWithoutReturningValues() {
        context.getSharedPreferences("aiah_legacy_secrets", Context.MODE_PRIVATE).edit()
            .putString("legacy_secret_AI_KEY", "super-secret-value")
            .putString("legacy_secret_BEARER", "token-123")
            .putString("regular_setting", "not-a-secret")
            .commit()

        val keys = CredentialMigration.findUnmigratedLegacyKeys(context)
        assertEquals(setOf("legacy_secret_AI_KEY", "legacy_secret_BEARER"), keys.toSet())
        assertFalse(keys.any { it.contains("super-secret-value") || it.contains("token-123") })
    }

    @Test
    fun emptyLegacyStoreHasNoPendingMigrationKeys() {
        assertTrue(CredentialMigration.findUnmigratedLegacyKeys(context).isEmpty())
    }

    @Test
    fun migrationMarkerIsNotReportedCompleteBeforeMigration() {
        assertFalse(CredentialMigration.isMigrationComplete(context))
    }
}
