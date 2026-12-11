package com.example.data.music.providers

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import android.util.Base64

/**
 * Implements Spotify OAuth 2.0 Authorization Code with PKCE (S256) for public mobile clients.
 * - Validates random CSRF `state` on redirect callback (`haritunes://callback`).
 * - Stores tokens in private SharedPreferences (never logs tokens or auth codes).
 * - Automatically refreshes expired access tokens using `refresh_token`.
 */
class SpotifyAuthManager(
    context: Context?,
    private val http: ProviderHttpClient = OkHttpProviderClient(),
    private val clientIdProvider: () -> String = { ProviderApiConfig.spotifyClientId },
    private val redirectUriProvider: () -> String = { ProviderApiConfig.spotifyRedirectUri }
) {
    private val appContext: Context? = context?.applicationContext
    private val prefs: SharedPreferences? by lazy {
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    private val tokenMutex = Mutex()

    private val _isAuthenticated = MutableStateFlow(false)
    val isAuthenticated: StateFlow<Boolean> = _isAuthenticated.asStateFlow()

    private val _authMessage = MutableStateFlow<String?>(null)
    val authMessage: StateFlow<String?> = _authMessage.asStateFlow()

    companion object {
        private const val PREFS_NAME = "hari_spotify_oauth_pkce"
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_REFRESH_TOKEN = "refresh_token"
        private const val KEY_EXPIRES_AT_MS = "expires_at_ms"
        private const val KEY_PENDING_VERIFIER = "pending_verifier"
        private const val KEY_PENDING_STATE = "pending_state"

        private const val AUTH_ENDPOINT = "https://accounts.spotify.com/authorize"
        private const val TOKEN_ENDPOINT = "https://accounts.spotify.com/api/token"
        private const val SCOPES = "user-read-private"

        @Volatile
        private var pendingCallbackUri: Uri? = null

        @Volatile
        private var activeManager: SpotifyAuthManager? = null

        fun onAuthCallbackIntent(intent: Intent?) {
            val data = intent?.data ?: return
            if (data.scheme.equals("haritunes", ignoreCase = true) &&
                data.host.equals("callback", ignoreCase = true)
            ) {
                pendingCallbackUri = data
            }
        }

        fun consumePendingCallbackUri(): Uri? {
            val uri = pendingCallbackUri
            pendingCallbackUri = null
            return uri
        }

        fun generateCodeVerifier(): String {
            val bytes = ByteArray(48)
            SecureRandom().nextBytes(bytes)
            return base64UrlNoPadding(bytes)
        }

        fun generateState(): String {
            val bytes = ByteArray(24)
            SecureRandom().nextBytes(bytes)
            return base64UrlNoPadding(bytes)
        }

        fun computeCodeChallengeS256(verifier: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(verifier.toByteArray(Charsets.US_ASCII))
            return base64UrlNoPadding(digest)
        }

        private fun base64UrlNoPadding(bytes: ByteArray): String {
            return try {
                Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
            } catch (_: Throwable) {
                // Fallback for pure JVM unit tests without Android Base64 shadows
                java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
            }
        }
    }

    init {
        activeManager = this
    }

    val isConfigured: Boolean
        get() = ProviderApiConfig.isConfiguredValue(clientIdProvider())

    private fun loadHasValidOrRefreshableSession(): Boolean {
        val p = prefs ?: return false
        val access = p.getString(KEY_ACCESS_TOKEN, "").orEmpty()
        val refresh = p.getString(KEY_REFRESH_TOKEN, "").orEmpty()
        val expiresAt = p.getLong(KEY_EXPIRES_AT_MS, 0L)
        return refresh.isNotBlank() || (access.isNotBlank() && expiresAt > System.currentTimeMillis() + 30_000L)
    }

    /**
     * Reads saved OAuth session state on Dispatchers.IO after startup so SharedPreferences
     * disk I/O never stalls MainActivity's initial SurfaceSyncGroup frame.
     */
    suspend fun hydrateSessionState() = withContext(Dispatchers.IO) {
        _isAuthenticated.value = loadHasValidOrRefreshableSession()
    }

    /**
     * Builds the Spotify PKCE authorization URL and persists verifier + CSRF state locally.
     */
    fun createAuthorizationUrl(): String? {
        val clientId = clientIdProvider()
        if (!ProviderApiConfig.isConfiguredValue(clientId)) return null
        val verifier = generateCodeVerifier()
        val state = generateState()
        val challenge = computeCodeChallengeS256(verifier)

        prefs?.edit()
            ?.putString(KEY_PENDING_VERIFIER, verifier)
            ?.putString(KEY_PENDING_STATE, state)
            ?.apply()

        return "$AUTH_ENDPOINT?response_type=code" +
            "&client_id=${urlEncode(clientId)}" +
            "&redirect_uri=${urlEncode(redirectUriProvider())}" +
            "&scope=${urlEncode(SCOPES)}" +
            "&state=${urlEncode(state)}" +
            "&code_challenge_method=S256" +
            "&code_challenge=${urlEncode(challenge)}"
    }

    fun launchAuthorization(context: Context): Boolean {
        val authUrl = createAuthorizationUrl() ?: run {
            _authMessage.value = "Set SPOTIFY_CLIENT_ID in Secrets panel before connecting Spotify."
            return false
        }
        return ProviderApiConfig.openSafeExternalUrl(context, authUrl)
    }

    /**
     * Handles the OAuth PKCE callback URI (`haritunes://callback?code=...&state=...`).
     * Verifies CSRF state before exchanging the authorization code for tokens.
     */
    suspend fun handleAuthorizationCallback(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            clearPendingPkce()
            _authMessage.value = "Spotify authorization cancelled ($error)."
            return@withContext false
        }

        val code = uri.getQueryParameter("code")?.trim().orEmpty()
        val returnedState = uri.getQueryParameter("state")?.trim().orEmpty()
        val expectedState = prefs?.getString(KEY_PENDING_STATE, "").orEmpty()
        val verifier = prefs?.getString(KEY_PENDING_VERIFIER, "").orEmpty()

        if (code.isBlank() || expectedState.isBlank() || returnedState != expectedState || verifier.isBlank()) {
            clearPendingPkce()
            _authMessage.value = "Spotify sign-in verification failed (invalid OAuth state)."
            return@withContext false
        }

        clearPendingPkce()
        exchangeCodeForTokens(code, verifier)
    }

    private suspend fun exchangeCodeForTokens(code: String, verifier: String): Boolean = tokenMutex.withLock {
        val clientId = clientIdProvider()
        if (!ProviderApiConfig.isConfiguredValue(clientId)) return false
        try {
            val resp = http.postForm(
                url = TOKEN_ENDPOINT,
                formFields = mapOf(
                    "grant_type" to "authorization_code",
                    "code" to code,
                    "redirect_uri" to redirectUriProvider(),
                    "client_id" to clientId,
                    "code_verifier" to verifier
                )
            )
            if (!resp.isSuccessful) {
                _authMessage.value = "Spotify token exchange failed (HTTP ${resp.code})."
                return false
            }
            val obj = JSONObject(resp.body)
            val accessToken = obj.optString("access_token").trim()
            val refreshToken = obj.optString("refresh_token").trim()
            val expiresInSec = obj.optLong("expires_in", 3600L)
            if (accessToken.isBlank()) {
                _authMessage.value = "Spotify returned an empty access token."
                return false
            }
            saveTokens(accessToken, refreshToken.ifBlank { null }, expiresInSec)
            _authMessage.value = "Connected to Spotify metadata search."
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _authMessage.value = "Spotify connection failed due to a network error."
            false
        }
    }

    /**
     * Returns a valid access token, automatically refreshing if expired.
     */
    suspend fun getValidAccessToken(): String? = withContext(Dispatchers.IO) {
        tokenMutex.withLock {
            val p = prefs ?: return@withLock null
            val access = p.getString(KEY_ACCESS_TOKEN, "").orEmpty()
            val expiresAt = p.getLong(KEY_EXPIRES_AT_MS, 0L)
            val now = System.currentTimeMillis()
            if (access.isNotBlank() && expiresAt > now + 60_000L) {
                return@withLock access
            }

            val refresh = p.getString(KEY_REFRESH_TOKEN, "").orEmpty()
            val clientId = clientIdProvider()
            if (refresh.isBlank() || !ProviderApiConfig.isConfiguredValue(clientId)) {
                _isAuthenticated.value = false
                return@withLock null
            }

            try {
                val resp = http.postForm(
                    url = TOKEN_ENDPOINT,
                    formFields = mapOf(
                        "grant_type" to "refresh_token",
                        "refresh_token" to refresh,
                        "client_id" to clientId
                    )
                )
                if (!resp.isSuccessful) {
                    if (resp.code == 400 || resp.code == 401) {
                        clearAllTokens()
                    }
                    return@withLock null
                }
                val obj = JSONObject(resp.body)
                val newAccess = obj.optString("access_token").trim()
                val newRefresh = obj.optString("refresh_token").trim().ifBlank { refresh }
                val expiresIn = obj.optLong("expires_in", 3600L)
                if (newAccess.isBlank()) return@withLock null
                saveTokens(newAccess, newRefresh, expiresIn)
                newAccess
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    fun disconnect() {
        clearAllTokens()
        _authMessage.value = "Disconnected from Spotify."
    }

    private fun saveTokens(accessToken: String, refreshToken: String?, expiresInSec: Long) {
        val expiresAtMs = System.currentTimeMillis() + (expiresInSec.coerceAtLeast(60L) * 1000L)
        val editor = prefs?.edit() ?: return
        editor.putString(KEY_ACCESS_TOKEN, accessToken)
        editor.putLong(KEY_EXPIRES_AT_MS, expiresAtMs)
        if (!refreshToken.isNullOrBlank()) {
            editor.putString(KEY_REFRESH_TOKEN, refreshToken)
        }
        editor.apply()
        _isAuthenticated.value = true
    }

    private fun clearPendingPkce() {
        prefs?.edit()
            ?.remove(KEY_PENDING_VERIFIER)
            ?.remove(KEY_PENDING_STATE)
            ?.apply()
    }

    private fun clearAllTokens() {
        prefs?.edit()
            ?.remove(KEY_ACCESS_TOKEN)
            ?.remove(KEY_REFRESH_TOKEN)
            ?.remove(KEY_EXPIRES_AT_MS)
            ?.remove(KEY_PENDING_VERIFIER)
            ?.remove(KEY_PENDING_STATE)
            ?.apply()
        _isAuthenticated.value = false
    }
}
