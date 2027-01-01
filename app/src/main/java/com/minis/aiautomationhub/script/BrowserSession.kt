package com.minis.aiautomationhub.script

import android.webkit.WebView
import androidx.webkit.Profile
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.security.MessageDigest

/**
 * A named, persistent WebView browsing profile.
 *
 * Profiles have independent cookies and site storage. The browser must never silently
 * fall back to WebView's process-wide Default profile: when MULTI_PROFILE is unavailable,
 * the caller receives null and must keep navigation disabled.
 */
class BrowserSession private constructor(
    val profile: Profile
) {
    val name: String
        get() = profile.name

    /** Must be called before the WebView performs its first navigation. */
    fun attachTo(webView: WebView) {
        check(WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            "WebView multi-profile support is unavailable"
        }
        WebViewCompat.setProfile(webView, profile.name)
    }

    /**
     * Clears data belonging only to this profile, never the global Default profile.
     * The result reports failures instead of silently claiming a complete wipe when one
     * of the stores throws. A successful callback means all requested APIs completed
     * without throwing; WebView does not expose a verifiable per-origin storage inventory.
     */
    fun clearBrowsingData(onComplete: (BrowserDataClearResult) -> Unit) {
        val failures = mutableListOf<String>()
        val cookies = profile.cookieManager
        try {
            cookies.removeAllCookies {
                try {
                    cookies.flush()
                } catch (_: Exception) {
                    failures += "cookies_flush"
                }
                try {
                    profile.webStorage.deleteAllData()
                } catch (_: Exception) {
                    failures += "web_storage"
                }
                try {
                    profile.geolocationPermissions.clearAll()
                } catch (_: Exception) {
                    failures += "geolocation"
                }
                onComplete(BrowserDataClearResult(failures.isEmpty(), failures.toList()))
            }
        } catch (_: Exception) {
            failures += "cookies"
            // The callback may not arrive after removeAllCookies throws synchronously.
            onComplete(BrowserDataClearResult(false, failures.toList()))
        }
    }

    companion object {
        /**
         * Returns null when the installed Android System WebView cannot isolate profiles.
         * Profile creation is deliberately fail-closed; using CookieManager.getInstance()
         * here would silently share cookies with unrelated WebViews.
         */
        fun createIfSupported(sessionId: String): BrowserSession? {
            if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return null
            return runCatching {
                val profileName = BrowserProfileNames.nameFor(sessionId)
                val profile = ProfileStore.getInstance().getOrCreateProfile(profileName)
                BrowserSession(profile)
            }.getOrNull()
        }
    }
}

/** Safe, non-sensitive summary of profile data-clear API failures. */
data class BrowserDataClearResult(
    val success: Boolean,
    val failedOperations: List<String> = emptyList()
)

/** Pure naming policy kept testable without a live Android WebView runtime. */
internal object BrowserProfileNames {
    fun nameFor(sessionId: String): String {
        // Never put the caller's identifier (which may contain account names or secrets)
        // into WebView profile metadata. A stable digest preserves persistence without disclosure.
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(sessionId.toByteArray(Charsets.UTF_8))
            .take(8)
            .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
        return "hub_$digest"
    }
}


/** Small explicit profile catalogue; raw labels are UI-only and never become WebView profile names. */
object BrowserProfileCatalog {
    data class Option(val id: String, val label: String)

    val options: List<Option> = listOf(
        Option("main", "ОСНОВНОЙ"),
        Option("personal", "ЛИЧНЫЙ"),
        Option("work", "РАБОТА")
    )

    fun isKnown(id: String): Boolean = options.any { it.id == id }

    fun sessionId(id: String): String {
        require(isKnown(id)) { "Unknown browser profile" }
        return "browser-manager-$id"
    }
}
