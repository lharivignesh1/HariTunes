package com.example.data.music

import android.util.Xml
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class PodcastRssService {
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    suspend fun searchPodcasts(query: String = "music"): Result<List<PodcastShow>> =
        withContext(Dispatchers.IO) {
            try {
                val encoded = URLEncoder.encode(query.ifBlank { "music" }, "UTF-8")
                val url = "https://itunes.apple.com/search?media=podcast&limit=12&term=$encoded"
                val req = Request.Builder().url(url).build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(Exception("Podcast directory HTTP ${resp.code}"))
                    }
                    val body = resp.body?.string().orEmpty()
                    val json = JSONObject(body)
                    val arr = json.optJSONArray("results") ?: return@withContext Result.success(emptyList())
                    val shows = mutableListOf<PodcastShow>()
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val feedUrl = item.optString("feedUrl", "").trim()
                        val title = item.optString("collectionName", "").trim()
                        if (feedUrl.isEmpty() || title.isEmpty()) continue
                        shows.add(
                            PodcastShow(
                                id = item.optLong("collectionId", i.toLong()).toString(),
                                title = title,
                                author = item.optString("artistName", "Podcast Creator"),
                                artworkUrl = item.optString("artworkUrl600", item.optString("artworkUrl100", "")),
                                feedUrl = feedUrl,
                                genre = item.optString("primaryGenreName", "Music"),
                                episodeCount = item.optInt("trackCount", 0)
                            )
                        )
                    }
                    Result.success(shows)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun fetchEpisodes(show: PodcastShow, limit: Int = 20): Result<List<PodcastEpisode>> =
        withContext(Dispatchers.IO) {
            try {
                val req = Request.Builder()
                    .url(show.feedUrl)
                    .header("User-Agent", "HariTunes-Android/1.0")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(Exception("RSS feed HTTP ${resp.code}"))
                    }
                    val xml = resp.body?.string().orEmpty()
                    val episodes = parseRssEpisodes(xml, show, limit)
                    Result.success(episodes)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun parseRssEpisodes(xml: String, show: PodcastShow, limit: Int): List<PodcastEpisode> {
        val episodes = mutableListOf<PodcastEpisode>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(StringReader(xml))

        var inItem = false
        var title = ""
        var description = ""
        var audioUrl = ""
        var pubDate = ""
        var durationSec = 0
        var idx = 0

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT && episodes.size < limit) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.orEmpty().lowercase()
                    when (tag) {
                        "item" -> {
                            inItem = true
                            title = ""
                            description = ""
                            audioUrl = ""
                            pubDate = ""
                            durationSec = 0
                        }
                        "title" -> if (inItem) title = safeReadText(parser)
                        "description", "itunes:summary" -> if (inItem && description.isBlank()) {
                            description = safeReadText(parser).replace(Regex("<[^>]*>"), "").trim()
                        }
                        "pubdate" -> if (inItem) pubDate = safeReadText(parser)
                        "itunes:duration" -> if (inItem) durationSec = parseDurationToSeconds(safeReadText(parser))
                        "enclosure" -> if (inItem) {
                            val type = parser.getAttributeValue(null, "type").orEmpty()
                            val url = parser.getAttributeValue(null, "url").orEmpty()
                            if (url.startsWith("http") && (type.contains("audio") || url.endsWith(".mp3") || url.endsWith(".m4a"))) {
                                audioUrl = url
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name.equals("item", ignoreCase = true) && inItem) {
                        if (title.isNotBlank() && audioUrl.isNotBlank()) {
                            episodes.add(
                                PodcastEpisode(
                                    id = "${show.id}_ep_${idx++}",
                                    showTitle = show.title,
                                    title = title.trim(),
                                    description = description.take(280),
                                    audioUrl = audioUrl,
                                    artworkUrl = show.artworkUrl,
                                    durationSec = durationSec,
                                    pubDate = pubDate.take(22)
                                )
                            )
                        }
                        inItem = false
                    }
                }
            }
            eventType = parser.next()
        }
        return episodes
    }

    private fun safeReadText(parser: XmlPullParser): String {
        return try {
            if (parser.next() == XmlPullParser.TEXT) parser.text.orEmpty() else ""
        } catch (_: Exception) {
            ""
        }
    }

    private fun parseDurationToSeconds(raw: String): Int {
        val clean = raw.trim()
        clean.toIntOrNull()?.let { return it }
        val parts = clean.split(":").mapNotNull { it.toIntOrNull() }
        return when (parts.size) {
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            2 -> parts[0] * 60 + parts[1]
            else -> 0
        }
    }
}
