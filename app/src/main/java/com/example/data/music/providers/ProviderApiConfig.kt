package com.example.data.music.providers

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.BuildConfig

/**
 * Central, secure configuration accessor for third-party music API keys
 * injected via Secrets Gradle Plugin (.env / .env.example -> BuildConfig).
 * Never hardcodes live credentials or exposes secrets in logs.
 */
object ProviderApiConfig {

    const val USER_AGENT = "HariTunes/1.0 (https://haritunes.app; contact@haritunes.app)"

    private val PLACEHOLDER_PREFIXES = listOf("YOUR_", "REPLACE_", "PLACEHOLDER", "CHANGEME", "EXAMPLE_")

    private val ALLOWED_EXTERNAL_HOSTS = setOf(
        "open.spotify.com",
        "spotify.com",
        "accounts.spotify.com",
        "www.youtube.com",
        "youtube.com",
        "m.youtube.com",
        "youtu.be",
        "archive.org",
        "www.archive.org",
        "audius.co",
        "www.audius.co",
        "www.jamendo.com",
        "jamendo.com",
        "creativecommons.org",
        "musicbrainz.org"
    )

    val YOUTUBE_VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")

    fun isConfiguredValue(raw: String?): Boolean {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return false
        val upper = trimmed.uppercase()
        return PLACEHOLDER_PREFIXES.none { upper.startsWith(it) } && trimmed != "null"
    }

    val audiusAppName: String
        get() = BuildConfig.AUDIUS_APP_NAME.trim().takeIf { isConfiguredValue(it) } ?: "HARI_TUNES"

    val jamendoClientId: String
        get() = BuildConfig.JAMENDO_CLIENT_ID.trim().takeIf { isConfiguredValue(it) } ?: ""

    val spotifyClientId: String
        get() = BuildConfig.SPOTIFY_CLIENT_ID.trim().takeIf { isConfiguredValue(it) } ?: ""

    val spotifyRedirectUri: String
        get() = BuildConfig.SPOTIFY_REDIRECT_URI.trim().ifBlank { "haritunes://callback" }

    val isYouTubeEnabled: Boolean
        get() = BuildConfig.YOUTUBE_ENABLED.trim().equals("true", ignoreCase = true)

    val youtubeApiKey: String
        get() = if (isYouTubeEnabled) {
            BuildConfig.YOUTUBE_API_KEY.trim().takeIf { isConfiguredValue(it) } ?: ""
        } else {
            ""
        }

    fun isValidYouTubeVideoId(videoId: String?): Boolean =
        !videoId.isNullOrBlank() && YOUTUBE_VIDEO_ID_REGEX.matches(videoId.trim())

    /**
     * Validates external links before launching an Android VIEW intent so only HTTPS
     * URLs belonging to known music/license domains can be opened.
     */
    fun isSafeExternalUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return try {
            val uri = Uri.parse(url.trim())
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.lowercase() ?: return false
            scheme == "https" && ALLOWED_EXTERNAL_HOSTS.any { allowed ->
                host == allowed || host.endsWith(".$allowed")
            }
        } catch (_: Exception) {
            false
        }
    }

    fun openSafeExternalUrl(context: Context, url: String): Boolean {
        if (!isSafeExternalUrl(url)) return false
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url.trim())).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
