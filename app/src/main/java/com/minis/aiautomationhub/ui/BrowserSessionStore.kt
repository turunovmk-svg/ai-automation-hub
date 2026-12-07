package com.minis.aiautomationhub.ui

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.security.MessageDigest

internal data class BrowserTabSnapshot(
    val id: String,
    val title: String,
    val url: String
)

internal data class BrowserSessionSnapshot(
    val tabs: List<BrowserTabSnapshot>,
    val activeTabId: String
)

internal object BrowserSessionStore {
    private const val PREFS = "browser_session"
    private const val TABS_KEY = "tabs_json"
    private const val ACTIVE_TAB_KEY = "active_tab_id"
    private const val MAX_TABS = 3
    private const val MAX_TITLE_LENGTH = 120
    private const val MAX_ID_LENGTH = 80
    private const val DEFAULT_URL = "https://example.com"

    fun profileNameForTab(tabId: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(tabId.toByteArray(Charsets.UTF_8))
        val suffix = digest.take(12).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
        return "hub_$suffix"
    }

    fun load(context: Context): BrowserSessionSnapshot {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val fallback = defaultSession()
        val decoded = decode(prefs.getString(TABS_KEY, null)) ?: fallback
        val requestedActiveId = prefs.getString(ACTIVE_TAB_KEY, decoded.activeTabId)
        val activeId = decoded.tabs.firstOrNull { it.id == requestedActiveId }?.id
            ?: decoded.tabs.first().id
        return decoded.copy(activeTabId = activeId)
    }

    fun save(context: Context, session: BrowserSessionSnapshot) {
        val normalized = normalizeSnapshot(session) ?: defaultSession()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(TABS_KEY, encode(normalized))
            .putString(ACTIVE_TAB_KEY, normalized.activeTabId)
            .apply()
    }

    internal fun encode(session: BrowserSessionSnapshot): String {
        val safe = normalizeSnapshot(session) ?: defaultSession()
        val array = JSONArray()
        safe.tabs.forEach { tab ->
            array.put(JSONObject()
                .put("id", tab.id)
                .put("title", tab.title)
                .put("url", tab.url))
        }
        return JSONObject()
            .put("activeTabId", safe.activeTabId)
            .put("tabs", array)
            .toString()
    }

    internal fun decode(raw: String?): BrowserSessionSnapshot? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val root = runCatching { JSONObject(raw) }.getOrNull()
            val array = root?.optJSONArray("tabs") ?: JSONArray(raw)
            val tabs = mutableListOf<BrowserTabSnapshot>()
            val seenIds = mutableSetOf<String>()
            for (index in 0 until minOf(array.length(), MAX_TABS)) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optString("id", "").take(MAX_ID_LENGTH)
                val url = normalizeBrowserUrl(item.optString("url", "")) ?: continue
                if (id.isBlank() || !seenIds.add(id)) continue
                val title = item.optString("title", "Браузер")
                    .filterNot { it.isISOControl() }
                    .take(MAX_TITLE_LENGTH)
                    .ifBlank { "Браузер" }
                tabs += BrowserTabSnapshot(id, title, url)
            }
            if (tabs.isEmpty()) return null
            val requestedActiveId = root?.optString("activeTabId", null)
            val activeId = tabs.firstOrNull { it.id == requestedActiveId }?.id ?: tabs.first().id
            BrowserSessionSnapshot(tabs, activeId)
        }.getOrNull()
    }

    private fun normalizeSnapshot(session: BrowserSessionSnapshot): BrowserSessionSnapshot? {
        val tabs = session.tabs.take(MAX_TABS).mapNotNull { tab ->
            val id = tab.id.take(MAX_ID_LENGTH)
            val url = normalizeBrowserUrl(tab.url) ?: return@mapNotNull null
            if (id.isBlank()) return@mapNotNull null
            BrowserTabSnapshot(
                id = id,
                title = tab.title.filterNot { it.isISOControl() }.take(MAX_TITLE_LENGTH).ifBlank { "Браузер" },
                url = url
            )
        }.distinctBy { it.id }
        if (tabs.isEmpty()) return null
        val activeId = tabs.firstOrNull { it.id == session.activeTabId }?.id ?: tabs.first().id
        return BrowserSessionSnapshot(tabs, activeId)
    }

    private fun defaultSession() = BrowserSessionSnapshot(
        tabs = listOf(BrowserTabSnapshot("tab-start-${UUID.randomUUID()}", "Стартовая", DEFAULT_URL)),
        activeTabId = "tab-start"
    ).let { snapshot ->
        snapshot.copy(activeTabId = snapshot.tabs.first().id)
    }
}
