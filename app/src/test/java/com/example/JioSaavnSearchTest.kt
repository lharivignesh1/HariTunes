package com.example

import com.example.data.music.JioSaavnApiClient
import com.example.data.music.QueryNormalizer
import com.example.data.music.SearchEngine
import com.example.data.music.SearchFilter
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

/**
 * Comprehensive verification suite for HARI TUNES JioSaavn search improvements:
 * 1. Exact song title & partial title matching
 * 2. Artist & album name matching
 * 3. Tamil (including Tamil script transliteration), Hindi, Telugu, Malayalam, Kannada & English
 * 4. Spelling variations & punctuation cleanup
 * 5. Maximum limit (40) & pagination (page 0 -> page 1) with strict ID deduplication
 * 6. Preserving valid original tracks, film versions, remixes, reprises & words like "Undercover"
 * 7. Fallback search queries & Primary -> Fallback JioSaavn API failover
 * 8. Multi-structure JSON response parsing & full song details resolution
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class JioSaavnSearchTest {

    private fun songJson(
        id: String,
        name: String,
        artist: String,
        album: String,
        language: String,
        duration: Int = 215,
        playCount: Long = 500_000L,
        withStreams: Boolean = true
    ): String {
        val streamsBlock = if (withStreams) {
            """
            "downloadUrl": [
              {"quality": "160kbps", "url": "https://aac.saavncdn.com/$id-160.mp4"},
              {"quality": "320kbps", "url": "https://aac.saavncdn.com/$id-320.mp4"}
            ],
            """.trimIndent()
        } else {
            ""
        }
        return """
        {
          "id": "$id",
          "name": "$name",
          "album": {"id": "alb_$id", "name": "$album"},
          "year": "2024",
          "duration": $duration,
          "language": "$language",
          "playCount": $playCount,
          "hasLyrics": true,
          "url": "https://www.jiosaavn.com/song/$id",
          "artists": {
            "primary": [{"id": "art_$id", "name": "$artist"}]
          },
          $streamsBlock
          "image": [
            {"quality": "150x150", "url": "https://c.saavncdn.com/$id-150.jpg"},
            {"quality": "500x500", "url": "https://c.saavncdn.com/$id-500.jpg"}
          ]
        }
        """.trimIndent()
    }

    @Test
    fun exactAndPartialTitle_returnsMaximumValidSongsWithoutDroppingFilmOrRemixVersions() = runTest {
        val capturedUrls = mutableListOf<String>()
        val api = JioSaavnApiClient(customJsonFetcher = { url ->
            capturedUrls.add(url)
            when {
                url.contains("/search/songs") -> JSONObject(
                    """
                    {
                      "success": true,
                      "data": {
                        "total": 80,
                        "start": 0,
                        "results": [
                          ${songJson("s_exact", "Aasa Kooda", "Sai Abhyankkar", "Aasa Kooda", "tamil", 216, 12_000_000)},
                          ${songJson("s_reprise", "Aasa Kooda (Unplugged)", "Sai Abhyankkar", "Aasa Kooda", "tamil", 185, 800_000)},
                          ${songJson("s_remix", "Aasa Kooda (Club Remix)", "Sai Abhyankkar", "Aasa Kooda", "tamil", 205, 450_000)},
                          ${songJson("s_undercover", "Undercover Love", "Anirudh Ravichander", "Discover OST", "english", 198, 250_000)}
                        ]
                      }
                    }
                    """.trimIndent()
                )
                url.contains("/search?query=") -> JSONObject(
                    """
                    {
                      "success": true,
                      "data": {
                        "topQuery": {
                          "results": [
                            {"id": "s_top", "title": "Aasa Kooda (From Think Indie)", "type": "song", "primaryArtists": "Sai Abhyankkar", "album": "Think Indie", "language": "tamil"}
                          ]
                        },
                        "songs": {"results": []},
                        "albums": {"results": []},
                        "artists": {"results": [{"id": "a1", "title": "Sai Abhyankkar"}]}
                      }
                    }
                    """.trimIndent()
                )
                else -> JSONObject("""{"success": true, "data": {}}""")
            }
        })

        val engine = SearchEngine(api)
        val result = engine.executeMultiPassSearch("Aasa Kooda").getOrThrow()

        // Verifies limit=40 & page=0 were requested
        assertTrue(capturedUrls.any { it.contains("/search/songs") && it.contains("limit=40") && it.contains("page=0") })
        // All 5 distinct song IDs returned by the API are preserved (including remix, unplugged, topQuery, and "Undercover")
        assertEquals(5, result.tracks.size)
        assertEquals("s_exact", result.tracks.first().id)
        assertTrue(result.tracks.any { it.id == "s_top" })
        assertTrue(result.tracks.any { it.id == "s_undercover" })
        assertTrue(result.hasMore)
        assertEquals(5, result.diagnostics.rawReturnedCount)
        assertEquals(5, result.diagnostics.displayedCount)
        assertEquals(0, result.diagnostics.rejectedByFilterCount)

        // Also verifies "Undercover" / "Discover" is NOT falsely rejected even under Originals Only
        val undercover = result.tracks.first { it.id == "s_undercover" }
        assertTrue(api.isCleanOriginalSong(undercover, allowRemix = false))
    }

    @Test
    fun tamilScriptTransliteration_andMultiLanguageSupport_preservesNonLatinQueries() = runTest {
        // Verify Unicode normalization preserves Tamil, Hindi, Telugu, Malayalam, Kannada scripts
        assertTrue(QueryNormalizer.normalizeUnicode("ஆசை கூட").isNotEmpty())
        assertTrue(QueryNormalizer.normalizeUnicode("तुम ही हो").isNotEmpty())
        assertTrue(QueryNormalizer.normalizeUnicode("సామి సామి").isNotEmpty())
        assertTrue(QueryNormalizer.normalizeUnicode("മലരേ").isNotEmpty())
        assertTrue(QueryNormalizer.normalizeUnicode("ಬೆಳಗೆದ್ದು").isNotEmpty())

        // Verify practical Tamil-to-Latin transliteration
        val munbeLatin = QueryNormalizer.transliterateTamilToLatin("முன்பே வா")
        assertTrue("Expected transliteration containing munbe, got: $munbeLatin", munbeLatin.contains("munbe"))
        assertTrue("Expected transliteration containing vaa, got: $munbeLatin", munbeLatin.contains("vaa"))

        val queriesSeen = mutableListOf<String>()
        val api = JioSaavnApiClient(customJsonFetcher = { url ->
            queriesSeen.add(url)
            when {
                url.contains("/search/songs") && url.lowercase().contains("munbe") -> JSONObject(
                    """
                    {
                      "success": true,
                      "data": {
                        "total": 2,
                        "start": 0,
                        "results": [
                          ${songJson("tm1", "Munbe Vaa", "A.R. Rahman, Shreya Ghoshal", "Sillunu Oru Kaadhal", "tamil", 358, 45_000_000)}
                        ]
                      }
                    }
                    """.trimIndent()
                )
                else -> JSONObject("""{"success": true, "data": {"total": 0, "start": 0, "results": []}}""")
            }
        })

        val engine = SearchEngine(api)
        val res = engine.executeMultiPassSearch("முன்பே வா").getOrThrow()

        assertEquals(1, res.tracks.size)
        assertEquals("Munbe Vaa", res.tracks.first().title)
        assertTrue(queriesSeen.any { it.lowercase().contains("munbe") })
    }

    @Test
    fun multiLanguageAndSpellingVariations_handlesHindiTeluguMalayalamKannadaEnglish() = runTest {
        val catalog = mapOf(
            "kesariya" to songJson("hi1", "Kesariya", "Arijit Singh, Pritam", "Brahmastra", "hindi", 268, 90_000_000),
            "butta bomma" to songJson("te1", "Butta Bomma", "Armaan Malik, Thaman S", "Ala Vaikunthapurramuloo", "telugu", 198, 60_000_000),
            "malare" to songJson("ml1", "Malare", "Vijay Yesudas, Rajesh Murugesan", "Premam", "malayalam", 315, 35_000_000),
            "belageddu" to songJson("kn1", "Belageddu", "Vijay Prakash, Ajaneesh Loknath", "Kirik Party", "kannada", 220, 22_000_000),
            "blinding lights" to songJson("en1", "Blinding Lights", "The Weeknd", "After Hours", "english", 200, 120_000_000),
            "vaathi coming" to songJson("tm2", "Vaathi Coming", "Anirudh Ravichander", "Master", "tamil", 229, 80_000_000)
        )

        val api = JioSaavnApiClient(customJsonFetcher = { url ->
            val lower = java.net.URLDecoder.decode(url, "UTF-8").lowercase()
            val matched = catalog.entries.firstOrNull { (k, _) -> lower.contains(k) }?.value
            if (url.contains("/search/songs") && matched != null) {
                JSONObject("""{"success": true, "data": {"total": 1, "start": 0, "results": [$matched]}}""")
            } else {
                JSONObject("""{"success": true, "data": {"total": 0, "start": 0, "results": []}}""")
            }
        })

        val engine = SearchEngine(api)

        // Spelling variations ("Kesaria" -> "Kesariya", "Buttabomma" -> "Butta Bomma", "Vathi Coming" -> "Vaathi Coming")
        assertEquals("hi1", engine.executeMultiPassSearch("Kesaria").getOrThrow().tracks.first().id)
        assertEquals("te1", engine.executeMultiPassSearch("Buttabomma").getOrThrow().tracks.first().id)
        assertEquals("tm2", engine.executeMultiPassSearch("Vathi Coming").getOrThrow().tracks.first().id)

        // Direct regional + English queries
        assertEquals("ml1", engine.executeMultiPassSearch("Malare").getOrThrow().tracks.first().id)
        assertEquals("kn1", engine.executeMultiPassSearch("Belageddu").getOrThrow().tracks.first().id)
        assertEquals("en1", engine.executeMultiPassSearch("Blinding Lights").getOrThrow().tracks.first().id)
    }

    @Test
    fun fallbackSearch_splitsTitleAndArtist_andFailsOverToSecondaryApi() = runTest {
        val hitUrls = mutableListOf<String>()
        val api = JioSaavnApiClient(customJsonFetcher = { url ->
            hitUrls.add(url)
            // Primary fails with network IO error -> must automatically fail over to FALLBACK_BASE_URL
            if (url.startsWith(JioSaavnApiClient.PRIMARY_BASE_URL)) {
                throw IOException("Primary edge worker timeout")
            }
            val decoded = java.net.URLDecoder.decode(url, "UTF-8").lowercase()
            if (url.contains("/search/songs") && decoded.contains("query=munbe vaa&")) {
                JSONObject(
                    """
                    {
                      "success": true,
                      "data": {
                        "total": 1,
                        "start": 0,
                        "results": [
                          ${songJson("fb1", "Munbe Vaa", "A.R. Rahman", "Sillunu Oru Kaadhal", "tamil")}
                        ]
                      }
                    }
                    """.trimIndent()
                )
            } else {
                JSONObject("""{"success": true, "data": {"total": 0, "start": 0, "results": []}}""")
            }
        })

        val engine = SearchEngine(api)
        val res = engine.executeMultiPassSearch("Munbe Vaa - A.R. Rahman (Official Full Song)").getOrThrow()

        assertEquals(1, res.tracks.size)
        assertEquals("fb1", res.tracks.first().id)
        assertTrue(hitUrls.any { it.startsWith(JioSaavnApiClient.FALLBACK_BASE_URL) })
    }

    @Test
    fun paginationAndStrictIdDeduplication_fetchesPage0AndPage1Cleanly() = runTest {
        val api = JioSaavnApiClient(customJsonFetcher = { url ->
            when {
                url.contains("/search/songs") && url.contains("page=0") -> JSONObject(
                    """
                    {
                      "success": true,
                      "data": {
                        "total": 60,
                        "start": 0,
                        "results": [
                          ${songJson("p1", "Kadhal", "Ilaiyaraaja", "Classic Film", "tamil")},
                          ${songJson("p2", "Kadhal", "Yuvan Shankar Raja", "Modern Film", "tamil")},
                          ${songJson("p1", "Kadhal", "Ilaiyaraaja", "Classic Film", "tamil")}
                        ]
                      }
                    }
                    """.trimIndent()
                )
                url.contains("/search/songs") && url.contains("page=1") -> JSONObject(
                    """
                    {
                      "success": true,
                      "data": {
                        "total": 60,
                        "start": 40,
                        "results": [
                          ${songJson("p3", "Kadhal Anukkal", "A.R. Rahman", "Enthiran", "tamil")}
                        ]
                      }
                    }
                    """.trimIndent()
                )
                else -> JSONObject("""{"success": true, "data": {}}""")
            }
        })

        val engine = SearchEngine(api)
        val page0 = engine.executeMultiPassSearch("Kadhal", page = 0).getOrThrow()
        // Same title by different artists (p1 vs p2) are BOTH preserved; duplicate ID p1 is deduped
        assertEquals(2, page0.tracks.size)
        assertTrue(page0.hasMore)

        val page1 = engine.executeMultiPassSearch("Kadhal", page = 1).getOrThrow()
        assertEquals(1, page1.tracks.size)
        assertEquals("p3", page1.tracks.first().id)
    }

    @Test
    fun variedResponseFormats_andSongDetailsFallbackRoute_parseAllFieldsSafely() = runTest {
        val api = JioSaavnApiClient(customJsonFetcher = { url ->
            when {
                url.contains("/search/songs") -> JSONObject(
                    """
                    {
                      "success": true,
                      "data": {
                        "total": 2,
                        "start": 0,
                        "results": [
                          {
                            "song_id": "legacy_1",
                            "song": "Vennilave &amp; Vennilave",
                            "primary_artists": "Hariharan, Sadhana Sargam",
                            "album": "Minsara Kanavu",
                            "language": "tamil",
                            "duration": "5:10",
                            "play_count": "1,500,000",
                            "image": "http://c.saavncdn.com/legacy1.jpg",
                            "url": "https://www.jiosaavn.com/song/vennilave/legacy_1",
                            "download_url": [
                              {"quality": "320kbps", "link": "http://aac.saavncdn.com/legacy_320.mp4"}
                            ]
                          },
                          {
                            "id": "moreinfo_2",
                            "title": "Uyire",
                            "more_info": {
                              "album": "Bombay",
                              "language": "tamil",
                              "duration": "430",
                              "artistMap": {
                                "primary_artists": [{"name": "A.R. Rahman"}, {"name": "Hariharan"}]
                              }
                            },
                            "url": "https://www.jiosaavn.com/song/uyire/moreinfo_2"
                          }
                        ]
                      }
                    }
                    """.trimIndent()
                )
                url.contains("/songs/moreinfo_2") -> JSONObject("""{"success": false}""")
                url.contains("/songs?ids=moreinfo_2") -> JSONObject(
                    """
                    {
                      "success": true,
                      "data": [
                        ${songJson("moreinfo_2", "Uyire", "A.R. Rahman, Hariharan", "Bombay", "tamil", 430)}
                      ]
                    }
                    """.trimIndent()
                )
                else -> JSONObject("""{"success": true, "data": {}}""")
            }
        })

        val page = api.searchSongsPage("Vennilave").getOrThrow()
        assertEquals(2, page.tracks.size)

        val t1 = page.tracks[0]
        assertEquals("legacy_1", t1.id)
        assertEquals("Vennilave & Vennilave", t1.title)
        assertEquals("Hariharan, Sadhana Sargam", t1.artist)
        assertEquals("Minsara Kanavu", t1.album)
        assertEquals("Tamil", t1.language)
        assertEquals(310, t1.durationSec)
        assertEquals(1_500_000L, t1.playCount)
        assertEquals("https://c.saavncdn.com/legacy1.jpg", t1.artworkUrl)
        assertEquals("https://aac.saavncdn.com/legacy_320.mp4", t1.streamOptions.first().url)
        assertEquals("https://www.jiosaavn.com/song/vennilave/legacy_1", t1.externalUrl)

        val t2 = page.tracks[1]
        assertEquals("moreinfo_2", t2.id)
        assertEquals("A.R. Rahman, Hariharan", t2.artist)
        assertEquals("Bombay", t2.album)
        assertEquals(430, t2.durationSec)
        assertTrue(t2.streamOptions.isEmpty())

        // Selecting t2 resolves complete song details via `/songs?ids=...` fallback route
        val detailed = api.fetchSongDetails("moreinfo_2").getOrThrow()
        assertNotNull(detailed)
        assertFalse(detailed!!.streamOptions.isEmpty())
        assertEquals("https://aac.saavncdn.com/moreinfo_2-320.mp4", api.getBestStreamUrl(detailed)?.url)
    }

    @Test
    fun albumAndArtistSearch_enrichesMatchingAlbumTracksAndRanksAppropriately() = runTest {
        val api = JioSaavnApiClient(customJsonFetcher = { url ->
            when {
                url.contains("/search/songs") -> JSONObject(
                    """
                    {
                      "success": true,
                      "data": {
                        "total": 1,
                        "start": 0,
                        "results": [
                          ${songJson("v1", "Vikram Title Track", "Anirudh Ravichander", "Vikram", "tamil")}
                        ]
                      }
                    }
                    """.trimIndent()
                )
                url.contains("/search?query=") -> JSONObject(
                    """
                    {
                      "success": true,
                      "data": {
                        "albums": {
                          "results": [{"id": "alb_vikram", "title": "Vikram", "primaryArtists": "Anirudh Ravichander"}]
                        },
                        "artists": {
                          "results": [{"id": "art_ani", "title": "Anirudh Ravichander"}]
                        }
                      }
                    }
                    """.trimIndent()
                )
                url.contains("/albums?id=alb_vikram") -> JSONObject(
                    """
                    {
                      "success": true,
                      "data": {
                        "id": "alb_vikram",
                        "name": "Vikram",
                        "songs": [
                          ${songJson("v1", "Vikram Title Track", "Anirudh Ravichander", "Vikram", "tamil")},
                          ${songJson("v2", "Pathala Pathala", "Kamal Haasan, Anirudh Ravichander", "Vikram", "tamil")},
                          ${songJson("v3", "Porkanda Singam", "Ravi G, Anirudh Ravichander", "Vikram", "tamil")}
                        ]
                      }
                    }
                    """.trimIndent()
                )
                else -> JSONObject("""{"success": true, "data": {}}""")
            }
        })

        val engine = SearchEngine(api)
        val albumRes = engine.executeMultiPassSearch("Vikram", activeFilter = SearchFilter.ALBUMS).getOrThrow()
        assertEquals(3, albumRes.tracks.size)
        assertTrue(albumRes.tracks.any { it.id == "v2" })
        assertTrue(albumRes.tracks.any { it.id == "v3" })
        assertTrue(albumRes.suggestions.contains("Vikram"))
    }
}
