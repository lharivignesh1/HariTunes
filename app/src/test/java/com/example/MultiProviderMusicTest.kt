package com.example

import com.example.data.music.MusicSource
import com.example.data.music.PlaybackType
import com.example.data.music.StreamOption
import com.example.data.music.Track
import com.example.data.music.providers.AudiusProvider
import com.example.data.music.providers.InternetArchiveProvider
import com.example.data.music.providers.JamendoProvider
import com.example.data.music.providers.LrclibProvider
import com.example.data.music.providers.MusicBrainzProvider
import com.example.data.music.providers.MusicProviderManager
import com.example.data.music.providers.ProviderApiConfig
import com.example.data.music.providers.ProviderHttpClient
import com.example.data.music.providers.ProviderHttpResponse
import com.example.data.music.providers.SpotifyAuthManager
import com.example.data.music.providers.SpotifyProvider
import com.example.data.music.providers.YouTubeProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Independent provider verification suite covering all 7 newly integrated music/metadata/lyrics
 * APIs, central MusicProviderManager deduplication & error isolation, licensing compliance,
 * PKCE security, and YouTube embed safety checks.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MultiProviderMusicTest {

    private class FakeProviderHttpClient(
        private val onGet: (url: String, headers: Map<String, String>) -> ProviderHttpResponse,
        private val onPost: (url: String, form: Map<String, String>) -> ProviderHttpResponse = { _, _ ->
            ProviderHttpResponse(200, "{}")
        }
    ) : ProviderHttpClient {
        val capturedUrls = mutableListOf<String>()
        val capturedHeaders = mutableListOf<Map<String, String>>()

        override suspend fun get(url: String, headers: Map<String, String>): ProviderHttpResponse {
            capturedUrls.add(url)
            capturedHeaders.add(headers)
            return onGet(url, headers)
        }

        override suspend fun postForm(
            url: String,
            formFields: Map<String, String>,
            headers: Map<String, String>
        ): ProviderHttpResponse {
            capturedUrls.add(url)
            capturedHeaders.add(headers)
            return onPost(url, formFields)
        }
    }

    @Test
    fun audiusProvider_normalizesStreamableAndGatedTracks_withPagination() = runTest {
        val fakeHttp = FakeProviderHttpClient(
            onGet = { url, _ ->
                when {
                    url == "https://api.audius.co" -> ProviderHttpResponse(
                        200,
                        """{"data":["https://dn1.audius.co"]}"""
                    )
                    url.contains("/v1/tracks/search") -> ProviderHttpResponse(
                        200,
                        """
                        {
                          "data": [
                            {
                              "id": "tr123",
                              "title": "Neon Horizon",
                              "duration": 214,
                              "genre": "Electronic",
                              "release_date": "2025-04-12",
                              "permalink": "/synthwave/neon-horizon",
                              "is_streamable": true,
                              "is_stream_gated": false,
                              "is_downloadable": true,
                              "is_download_gated": false,
                              "access": {"stream": true, "download": true},
                              "user": {"name": "Luna Wave", "handle": "lunawave"},
                              "artwork": {"480x480": "https://cdn.audius.co/art480.jpg"}
                            },
                            {
                              "id": "tr999",
                              "title": "Collector Vault",
                              "duration": 180,
                              "permalink": "/vault/collector",
                              "is_streamable": true,
                              "is_stream_gated": true,
                              "access": {"stream": false, "download": false},
                              "user": {"name": "Vault Artist"}
                            }
                          ]
                        }
                        """.trimIndent()
                    )
                    else -> ProviderHttpResponse(404, "{}")
                }
            }
        )

        val audius = AudiusProvider(http = fakeHttp, appNameProvider = { "HARI_TUNES" })
        val result = audius.searchTracks("neon", limit = 2, page = 1)

        assertNull(result.error)
        assertEquals(2, result.tracks.size)
        assertTrue(result.hasMore)
        assertTrue(fakeHttp.capturedUrls.any { it.contains("offset=2") && it.contains("app_name=HARI_TUNES") })

        val streamable = result.tracks[0]
        assertEquals("audius_tr123", streamable.id)
        assertEquals("Audius", streamable.sourceProvider)
        assertEquals(PlaybackType.DIRECT_STREAM, streamable.playbackType)
        assertTrue(streamable.isPlayable)
        assertTrue(streamable.isDownloadable)
        assertEquals("https://dn1.audius.co/v1/tracks/tr123/stream?app_name=HARI_TUNES", streamable.streamOptions.first().url)

        val gated = result.tracks[1]
        assertEquals(PlaybackType.EXTERNAL_PLAYBACK, gated.playbackType)
        assertFalse(gated.isPlayable)
        assertTrue(gated.streamOptions.isEmpty())
        assertEquals("https://audius.co/vault/collector", gated.externalUrl)
    }

    @Test
    fun jamendoProvider_enforcesCreativeCommonsLicenseAndDownloadFlags() = runTest {
        val fakeHttp = FakeProviderHttpClient(
            onGet = { _, _ ->
                ProviderHttpResponse(
                    200,
                    """
                    {
                      "headers": {"status": "success"},
                      "results": [
                        {
                          "id": "5510",
                          "name": "Midnight Breeze",
                          "artist_name": "Indie Acoustic",
                          "album_name": "Quiet Nights",
                          "duration": 195,
                          "releasedate": "2024-09-01",
                          "album_image": "https://img.jamendo.com/5510.jpg",
                          "audio": "https://mp3d.jamendo.com/?trackid=5510&format=mp32",
                          "audiodownload_allowed": false,
                          "license_ccurl": "https://creativecommons.org/licenses/by-nc-nd/3.0/",
                          "shareurl": "https://www.jamendo.com/track/5510"
                        },
                        {
                          "id": "5511",
                          "name": "Open Sky",
                          "artist_name": "Free Ensemble",
                          "duration": 210,
                          "audio": "https://mp3d.jamendo.com/?trackid=5511&format=mp32",
                          "audiodownload_allowed": true,
                          "license_ccurl": "https://creativecommons.org/licenses/by-sa/4.0/"
                        }
                      ]
                    }
                    """.trimIndent()
                )
            }
        )

        val jamendo = JamendoProvider(http = fakeHttp, clientIdProvider = { "test_jamendo_id" })
        val res = jamendo.searchTracks("midnight", limit = 10, page = 0)

        assertEquals(2, res.tracks.size)
        assertTrue(fakeHttp.capturedUrls.first().contains("include=licenses"))
        assertTrue(fakeHttp.capturedUrls.first().contains("audioformat=mp32"))

        val restricted = res.tracks[0]
        assertEquals(PlaybackType.DIRECT_STREAM, restricted.playbackType)
        assertFalse(restricted.isDownloadable)
        val restrictedLicense = requireNotNull(restricted.license)
        assertEquals("CC BY-NC-ND", restrictedLicense.name)
        assertFalse(restrictedLicense.commercialAllowed)
        assertTrue(restrictedLicense.attributionRequired)
        assertTrue(restrictedLicense.noDerivatives)

        val openCc = res.tracks[1]
        assertTrue(openCc.isDownloadable)
        val openLicense = requireNotNull(openCc.license)
        assertTrue(openLicense.commercialAllowed)
        assertTrue(openLicense.shareAlike)
    }

    @Test
    fun spotifyProvider_usesExternalPlaybackOnly_andPkceChallengeIsValid() = runTest {
        val verifier = SpotifyAuthManager.generateCodeVerifier()
        val challenge = SpotifyAuthManager.computeCodeChallengeS256(verifier)
        assertTrue(verifier.length >= 43)
        assertTrue(challenge.length >= 43)
        assertNotEquals(verifier, challenge)
        assertFalse(challenge.contains("="))

        val fakeHttp = FakeProviderHttpClient(
            onGet = { _, _ ->
                ProviderHttpResponse(
                    200,
                    """
                    {
                      "tracks": {
                        "items": [
                          {
                            "id": "4cOdK2wGLETKBW3PvgPWqT",
                            "name": "Starlight Echo",
                            "duration_ms": 213000,
                            "explicit": false,
                            "artists": [{"name": "Synth Duo"}],
                            "album": {
                              "name": "Galaxy LP",
                              "release_date": "2025-01-15",
                              "images": [{"url": "https://i.scdn.co/image/starlight"}]
                            },
                            "external_urls": {"spotify": "https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT"}
                          }
                        ]
                      }
                    }
                    """.trimIndent()
                )
            }
        )

        val auth = SpotifyAuthManager(context = null, http = fakeHttp, clientIdProvider = { "sp_client_id" })
        val spotify = SpotifyProvider(authManager = auth, http = fakeHttp, tokenOverrideProvider = { "fake_bearer_token" })
        val res = spotify.searchTracks("starlight")

        assertEquals(1, res.tracks.size)
        val track = res.tracks.first()
        assertEquals("Spotify", track.sourceProvider)
        assertEquals(PlaybackType.EXTERNAL_PLAYBACK, track.playbackType)
        assertFalse(track.isPlayable)
        assertFalse(track.isDownloadable)
        assertTrue(track.streamOptions.isEmpty())
        assertEquals("https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT", track.externalUrl)
        assertTrue(track.playbackNote.contains("Open in Spotify"))
    }

    @Test
    fun youTubeProvider_parsesIsoDuration_validatesVideoId_andUsesOfficialEmbedType() = runTest {
        assertEquals(225, YouTubeProvider.parseIso8601DurationSec("PT3M45S"))
        assertEquals(3725, YouTubeProvider.parseIso8601DurationSec("PT1H2M5S"))
        assertTrue(ProviderApiConfig.isValidYouTubeVideoId("dQw4w9WgXcQ"))
        assertFalse(ProviderApiConfig.isValidYouTubeVideoId("bad<script>"))

        val fakeHttp = FakeProviderHttpClient(
            onGet = { url, _ ->
                if (url.contains("/search?")) {
                    ProviderHttpResponse(
                        200,
                        """
                        {
                          "nextPageToken": "NEXT_PAGE_2",
                          "items": [
                            {
                              "id": {"videoId": "dQw4w9WgXcQ"},
                              "snippet": {
                                "title": "Official Music Video &amp; Live",
                                "channelTitle": "Artist VEVO",
                                "publishedAt": "2024-06-10T00:00:00Z",
                                "thumbnails": {"high": {"url": "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"}}
                              }
                            }
                          ]
                        }
                        """.trimIndent()
                    )
                } else {
                    ProviderHttpResponse(
                        200,
                        """
                        {
                          "items": [
                            {"id": "dQw4w9WgXcQ", "contentDetails": {"duration": "PT3M33S"}}
                          ]
                        }
                        """.trimIndent()
                    )
                }
            }
        )

        // Verify disabled mode makes zero API calls, emits clear notice, and produces no error
        val disabledYt = YouTubeProvider(
            http = fakeHttp,
            apiKeyProvider = { "" },
            enabledProvider = { false }
        )
        assertFalse(disabledYt.isEnabled)
        assertFalse(disabledYt.isConfigured)
        assertFalse(disabledYt.getStatus().enabled)
        val disabledRes = disabledYt.searchTracks("official music")
        assertNull(disabledRes.error)
        assertTrue(disabledRes.tracks.isEmpty())
        assertTrue(disabledRes.notice?.contains("temporarily disabled", ignoreCase = true) == true)
        assertTrue(fakeHttp.capturedUrls.isEmpty())

        // Verify optional enabled mode works once opted in with YOUTUBE_ENABLED=true + YOUTUBE_API_KEY
        val yt = YouTubeProvider(
            http = fakeHttp,
            apiKeyProvider = { "test_yt_key" },
            enabledProvider = { true }
        )
        val res = yt.searchTracks("official music")

        assertTrue(res.hasMore)
        assertEquals(1, res.tracks.size)
        val track = res.tracks.first()
        assertEquals(PlaybackType.EMBEDDED_PLAYER, track.playbackType)
        assertEquals("dQw4w9WgXcQ", track.embedVideoId)
        assertEquals(213, track.durationSec)
        assertEquals("Official Music Video & Live", track.title)
        assertTrue(track.streamOptions.isEmpty())
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", track.externalUrl)
    }

    @Test
    fun internetArchiveProvider_verifiesItemRightsBeforeEnablingStream() = runTest {
        val fakeHttp = FakeProviderHttpClient(
            onGet = { url, _ ->
                when {
                    url.contains("advancedsearch.php") -> ProviderHttpResponse(
                        200,
                        """
                        {
                          "response": {
                            "numFound": 2,
                            "docs": [
                              {"identifier": "pd_symphony_01", "title": "Moonlight Sonata", "creator": "Beethoven"},
                              {"identifier": "restricted_rec_02", "title": "Private Broadcast", "creator": "Archive"}
                            ]
                          }
                        }
                        """.trimIndent()
                    )
                    url.contains("/metadata/pd_symphony_01") -> ProviderHttpResponse(
                        200,
                        """
                        {
                          "metadata": {
                            "title": "Moonlight Sonata",
                            "creator": "Beethoven",
                            "date": "1920",
                            "licenseurl": "https://creativecommons.org/publicdomain/mark/1.0/"
                          },
                          "files": [
                            {"name": "sonata.mp3", "format": "VBR MP3", "length": "312.4"}
                          ]
                        }
                        """.trimIndent()
                    )
                    url.contains("/metadata/restricted_rec_02") -> ProviderHttpResponse(
                        200,
                        """
                        {
                          "metadata": {
                            "title": "Private Broadcast",
                            "creator": "Archive",
                            "rights": "All Rights Reserved"
                          },
                          "files": [
                            {"name": "broadcast.mp3", "format": "VBR MP3", "length": "120"}
                          ]
                        }
                        """.trimIndent()
                    )
                    else -> ProviderHttpResponse(404, "{}")
                }
            }
        )

        val archive = InternetArchiveProvider(http = fakeHttp)
        val res = archive.searchTracks("sonata", limit = 5)
        assertEquals(2, res.tracks.size)

        val publicDomain = res.tracks.first { it.id == "archive_pd_symphony_01" }
        assertEquals(PlaybackType.DIRECT_STREAM, publicDomain.playbackType)
        assertTrue(publicDomain.isPlayable)
        assertTrue(publicDomain.isDownloadable)
        assertEquals("Public Domain", publicDomain.license?.name)
        assertEquals(312, publicDomain.durationSec)

        val restricted = res.tracks.first { it.id == "archive_restricted_rec_02" }
        assertEquals(PlaybackType.EXTERNAL_PLAYBACK, restricted.playbackType)
        assertFalse(restricted.isPlayable)
        assertFalse(restricted.isDownloadable)
        assertTrue(restricted.streamOptions.isEmpty())
    }

    @Test
    fun musicBrainzProvider_enrichesMetadata_andSendsUserAgent() = runTest {
        val fakeHttp = FakeProviderHttpClient(
            onGet = { _, _ ->
                ProviderHttpResponse(
                    200,
                    """
                    {
                      "recordings": [
                        {
                          "id": "mbid-rec-001",
                          "title": "Aasa Kooda",
                          "length": 215000,
                          "first-release-date": "2024-06-13",
                          "artist-credit": [{"name": "Sai Abhyankkar", "artist": {"id": "mbid-art-001", "name": "Sai Abhyankkar"}}],
                          "releases": [{"id": "mbid-rel-001", "title": "Aasa Kooda Single", "country": "IN", "date": "2024-06-13"}],
                          "tags": [{"name": "tamil pop"}]
                        }
                      ]
                    }
                    """.trimIndent()
                )
            }
        )

        val mb = MusicBrainzProvider(http = fakeHttp, minRequestIntervalMs = 0L)
        val meta = mb.enrichTrack(Track(id = "t1", title = "Aasa Kooda", artist = "Sai Abhyankkar", durationSec = 215))

        assertNotNull(meta)
        assertEquals("mbid-rec-001", meta!!.recordingMbid)
        assertEquals("2024-06-13", meta.releaseDate)
        assertEquals("IN", meta.country)
        assertEquals(listOf("tamil pop"), meta.genres)
        assertTrue(fakeHttp.capturedHeaders.first()["User-Agent"]?.startsWith("HariTunes/") == true)
    }

    @Test
    fun lrclibProvider_fetchesSyncedLrc_andReturnsNullWhenMissing() = runTest {
        val fakeHttp = FakeProviderHttpClient(
            onGet = { url, _ ->
                if (url.contains("Unknown")) {
                    ProviderHttpResponse(404, "")
                } else {
                    ProviderHttpResponse(
                        200,
                        """
                        {
                          "trackName": "Test Song",
                          "artistName": "Test Artist",
                          "duration": 180,
                          "instrumental": false,
                          "syncedLyrics": "[00:05.00]Line one\n[00:12.50]Line two"
                        }
                        """.trimIndent()
                    )
                }
            }
        )

        val lrclib = LrclibProvider(http = fakeHttp)
        val found = lrclib.fetchLyrics(Track(id = "s1", title = "Test Song", artist = "Test Artist", durationSec = 180), 180_000L)
        assertNotNull(found)
        assertTrue(found!!.isTimeSynced)
        assertEquals(2, found.syncedLines.size)
        assertEquals(5_000L, found.syncedLines[0].timestampMs)

        // Never fabricate fake lyrics when API returns 404/empty
        val missing = lrclib.fetchLyrics(Track(id = "s2", title = "Unknown Song", artist = "Nobody"), 100_000L)
        assertNull(missing)
    }

    @Test
    fun musicProviderManager_deduplicatesIdenticalTracks_preservesVersions_andIsolatesProviderFailures() = runTest {
        // 1. Deduplication test: same song on Spotify (external) & Audius (direct stream) merges to Audius,
        //    while Acoustic / Remix versions remain distinct.
        val spotifyOriginal = Track(
            id = "spotify_1",
            title = "Midnight City",
            artist = "M83",
            durationSec = 243,
            sourceProvider = "Spotify",
            playbackType = PlaybackType.EXTERNAL_PLAYBACK,
            isPlayable = false
        )
        val audiusOriginal = Track(
            id = "audius_1",
            title = "Midnight City",
            artist = "M83",
            durationSec = 244, // within 4s tolerance
            sourceProvider = "Audius",
            playbackType = PlaybackType.DIRECT_STREAM,
            streamOptions = listOf(StreamOption("Stream", "https://dn1.audius.co/v1/tracks/1/stream")),
            isPlayable = true
        )
        val acousticVersion = Track(
            id = "audius_2",
            title = "Midnight City (Acoustic)",
            artist = "M83",
            durationSec = 244,
            sourceProvider = "Audius",
            playbackType = PlaybackType.DIRECT_STREAM,
            streamOptions = listOf(StreamOption("Stream", "https://dn1.audius.co/v1/tracks/2/stream")),
            isPlayable = true
        )

        val deduped = MusicProviderManager.deduplicateTracks(listOf(spotifyOriginal, audiusOriginal, acousticVersion))
        assertEquals(2, deduped.size)
        assertEquals("audius_1", deduped[0].id) // Direct stream preferred over external duplicate
        assertEquals("audius_2", deduped[1].id) // Distinct Acoustic version preserved

        // 2. Error isolation test: if Internet Archive throws an exception, Audius results still succeed cleanly
        val okAudiusHttp = FakeProviderHttpClient(
            onGet = { url, _ ->
                if (url == "https://api.audius.co") ProviderHttpResponse(200, """{"data":["https://dn1.audius.co"]}""")
                else ProviderHttpResponse(
                    200,
                    """{"data":[{"id":"ok1","title":"Resilient Track","duration":190,"is_streamable":true,"is_stream_gated":false,"user":{"name":"Artist A"}}]}"""
                )
            }
        )
        val failingHttp = FakeProviderHttpClient(
            onGet = { _, _ -> throw RuntimeException("Simulated 503 outage") }
        )

        val manager = MusicProviderManager(
            jioSaavnApi = null,
            jioSaavnSearchEngine = null,
            audiusProvider = AudiusProvider(http = okAudiusHttp, appNameProvider = { "HARI_TUNES" }),
            jamendoProvider = JamendoProvider(http = failingHttp, clientIdProvider = { "" }),
            spotifyProvider = SpotifyProvider(
                authManager = SpotifyAuthManager(context = null, http = failingHttp, clientIdProvider = { "" }),
                http = failingHttp
            ),
            youTubeProvider = YouTubeProvider(http = failingHttp, apiKeyProvider = { "" }),
            internetArchiveProvider = InternetArchiveProvider(http = failingHttp),
            musicBrainzProvider = MusicBrainzProvider(http = failingHttp, minRequestIntervalMs = 0L),
            lrclibProvider = LrclibProvider(http = failingHttp)
        )

        val searchResult = manager.searchGlobal("resilient", source = MusicSource.ALL)
        assertEquals(1, searchResult.tracks.size)
        assertEquals("audius_ok1", searchResult.tracks.first().id)
        assertTrue(searchResult.providerErrors.containsKey("Internet Archive"))
    }
}
