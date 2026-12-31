package com.minis.aiautomationhub.script

/**
 * Names-only secret inventory for preflight and settings screens.
 *
 * Values are deliberately never read: the inventory reports missing, unused and
 * unreadable references without exposing credentials to UI, logs, exports or AI prompts.
 */
data class SecretInventory(
    val requiredNames: Set<String>,
    val availableNames: Set<String>,
    val missingNames: Set<String>,
    val unusedNames: Set<String>,
    val corruptedNames: Set<String>
) {
    val hasBlockingIssues: Boolean
        get() = missingNames.isNotEmpty() || corruptedNames.any(requiredNames::contains)

    companion object {
        fun inspect(requiredNames: Set<String>, store: SecretStore = AppSecrets): SecretInventory {
            val required = requiredNames.filter(String::isNotBlank).toSortedSet()
            val available = store.names().filter(String::isNotBlank).toSortedSet()
            val corrupted = store.corruptedNames().filter(String::isNotBlank).toSortedSet()
            return SecretInventory(
                requiredNames = required,
                availableNames = available,
                missingNames = (required - available - corrupted).toSortedSet(),
                unusedNames = (available - required).toSortedSet(),
                corruptedNames = corrupted
            )
        }
    }
}
