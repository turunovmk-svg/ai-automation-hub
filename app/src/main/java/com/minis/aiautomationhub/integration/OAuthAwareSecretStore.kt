package com.minis.aiautomationhub.integration

import android.content.Context
import com.minis.aiautomationhub.android.AndroidSecretStore
import com.minis.aiautomationhub.script.SecretStore

/**
 * Resolves the X OAuth access-token placeholder through the refresh-aware OAuth
 * client. The OAuth client itself uses the raw AndroidSecretStore, preventing
 * recursive lookup while keeping all other secrets unchanged.
 */
internal class OAuthAwareSecretStore(
    private val delegate: SecretStore,
    private val xAccessToken: () -> String?
) : SecretStore {
    constructor(context: Context) : this(
        AndroidSecretStore(context.applicationContext),
        { XOAuthClient(context.applicationContext).accessToken() }
    )

    override fun get(name: String): String? =
        if (name == X_ACCESS_TOKEN_SECRET) xAccessToken() else delegate.get(name)

    override fun put(name: String, value: String) = delegate.put(name, value)

    override fun delete(name: String) = delegate.delete(name)

    override fun names(): List<String> = delegate.names()

    companion object {
        const val X_ACCESS_TOKEN_SECRET = "twitter_oauth_access_token"
    }
}
