package com.tx24.spicyplayer.remote

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences

/** The Client ID and the sign-in, kept on this phone only. */
@SuppressLint("ApplySharedPref") // A replaced refresh token is worthless at once, so the new one must be on disk.
internal class SpotifyPrefs(context: Context) : SpotifyStore {
    private val prefs = context.getSharedPreferences(SPOTIFY_STORE, Context.MODE_PRIVATE)

    /** The Client ID the user typed in; blank for the built-in one. */
    var ownClientId: String
        get() = text("clientId").orEmpty()
        set(value) = prefs.edit().putString("clientId", value).apply()

    override var tokens: SpotifyTokens?
        get() = SpotifyTokens(
            clientId = text("tokenClientId") ?: return null,
            access = text("access") ?: return null,
            accessUntilMs = prefs.getLong("accessUntil", 0L),
            refresh = text("refresh") ?: return null,
            signedInAtMs = prefs.getLong("signedInAt", 0L),
        )
        set(value) {
            prefs.edit()
                .putString("tokenClientId", value?.clientId)
                .putString("access", value?.access)
                .putLong("accessUntil", value?.accessUntilMs ?: 0L)
                .putString("refresh", value?.refresh)
                .putLong("signedInAt", value?.signedInAtMs ?: 0L)
                .commit()
        }

    override var pending: PendingSignIn?
        get() = PendingSignIn(
            clientId = text("pendingClientId") ?: return null,
            state = text("pendingState") ?: return null,
            verifier = text("pendingVerifier") ?: return null,
        )
        set(value) {
            prefs.edit()
                .putString("pendingClientId", value?.clientId)
                .putString("pendingState", value?.state)
                .putString("pendingVerifier", value?.verifier)
                .commit()
        }

    override var expired: Boolean
        get() = prefs.getBoolean("expired", false)
        set(value) = prefs.edit().putBoolean("expired", value).apply()

    private fun text(key: String): String? = prefs.getString(key, null)
}

/**
 * The Client ID in what was typed or pasted; null when it doesn't have the shape of one. A client
 * secret has the same shape, so it can't be told apart. Keyboards like to start with a capital.
 */
internal fun clientIdIn(text: String): String? = text.trim().lowercase().takeIf(Regex("[0-9a-f]{32}")::matches)
