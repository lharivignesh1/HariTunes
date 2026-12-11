package com.example.data.music.providers

import com.example.data.music.MusicSource
import com.example.data.music.PlaybackType
import com.example.data.music.ProviderStatus
import com.example.data.music.StreamOption
import com.example.data.music.Track
import com.example.data.music.TrackLicenseInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Official Internet Archive API provider (https://archive.org/developers/).
 * Uses Advanced Search (`advancedsearch.php`) + item-level `/metadata/{identifier}` inspection.
 *
 * Strictly verifies item-level usage rights (`licenseurl` and `rights`) before enabling
 * playback or downloads — never assumes every archived recording is public domain.
 */
class InternetArchiveProvider(
    private val http: ProviderHttpClient = OkHttpProviderClient()
) : MusicSourceProvider {

    override val providerId: String = "internet_archive"
    override val displayName: String = "Internet Archive"
    override val source: MusicSource = MusicSource.INTERNET_ARCHIVE
    override val isConfigured: Boolean get() = true

    companion object {
        private const val SEARCH_ENDPOINT = "https://archive.org/advancedsearch.php"
        private const val METADATA_BASE = "https://archive.org/metadata"
        private const val DOWNLOAD_BASE = "https://archive.org/download"
        private const val DETAILS_BASE = "https://archive.org/details"

        private val PREFERRED_AUDIO_EXTENSIONS = listOf(".mp3", ".m4a", ".ogg")

        /**
         * Evaluates item-level Internet Archive `licenseurl` and `rights` fields.
         * Only explicitly public-domain or verified Creative Commons recordings are permitted
         * for direct streaming/download; ambiguous or restricted rights fall back to external link.
         */
        fun evaluateUsageRights(licenseUrlRaw: String, rightsRaw: String): Pair<Boolean, TrackLicenseInfo> {
            val licenseUrl = licenseUrlRaw.trim()
            val rights = rightsRaw.trim()
            val combined = "$licenseUrl $rights".lowercase()

            if (combined.contains("all rights reserved") || combined.contains("copyrighted") || combined.contains("restricted")) {
                return false to TrackLicenseInfo(
                    name = "Rights Restricted",
                    url = licenseUrl,
                    commercialAllowed = false,
                    attributionRequired = true,
                    downloadAllowed = false,
                    summary = "Rights restricted on Internet Archive; open item page to review terms."
                )
            }

            if (combined.contains("publicdomain/mark") ||
                combined.contains("publicdomain/zero") ||
                combined.contains("creativecommons.org/publicdomain") ||
                combined.contains("public domain")
            ) {
                return true to TrackLicenseInfo(
                    name = "Public Domain",
                    url = licenseUrl,
                    commercialAllowed = true,
                    attributionRequired = false,
                    shareAlike = false,
                    noDerivatives = false,
                    downloadAllowed = true,
                    summary = "Verified Public Domain recording on Internet Archive."
                )
            }

            if (licenseUrl.lowercase().contains("creativecommons.org/licenses/")) {
                val cc = JamendoProvider.parseCreativeCommonsLicense(licenseUrl, audioDownloadAllowed = true)
                return true to cc
            }

            return false to TrackLicenseInfo(
                name = "Rights Unverified",
                url = licenseUrl,
                commercialAllowed = false,
                attributionRequired = true,
                downloadAllowed = false,
                summary = rights.ifBlank { "Item license could not be verified as open/public domain; view on Archive.org." }
            )
        }

        internal fun parseDurationSeconds(raw: String?): Int {
            if (raw.isNullOrBlank()) return 0
            val trimmed = raw.trim()
            trimmed.toDoubleOrNull()?.let { return it.toInt().coerceAtLeast(0) }
            val parts = trimmed.split(":").mapNotNull { it.toIntOrNull() }
            return when (parts.size) {
                2 -> (parts[0] * 60 + parts[1]).coerceAtLeast(0)
                3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]).coerceAtLeast(0)
                else -> 0
            }
        }
    }

    override fun getStatus(): ProviderStatus = ProviderStatus(
        id = providerId,
        name = displayName,
        category = "Public Domain & Archival Audio",
        configured = true,
        requiresCredentials = false,
        playbackCapability = "Rights-Verified Stream / Archive Link",
        statusDetail = "Active (Verifies item-level usage rights before playback)"
    )

    override suspend fun searchTracks(query: String, limit: Int, page: Int): ProviderSearchResult =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isBlank()) {
                return@withContext ProviderSearchResult(providerId, displayName, emptyList())
            }
            try {
                val safeLimit = limit.coerceIn(1, 15)
                val archivePage = page.coerceAtLeast(0) + 1
                // Escape quotes so user query cannot break Archive Lucene syntax
                val safeQuery = trimmed.replace("\"", "").replace("(", "").replace(")", "")
                val luceneQuery = "mediatype:audio AND ($safeQuery)"
                val url = "$SEARCH_ENDPOINT?q=${urlEncode(luceneQuery)}" +
                    "&fl[]=identifier&fl[]=title&fl[]=creator&fl[]=date&fl[]=licenseurl&fl[]=rights&fl[]=collection" +
                    "&rows=$safeLimit&page=$archivePage&output=json"

                val resp = http.get(url)
                if (resp.isRateLimited) {
                    return@withContext ProviderSearchResult(
                        providerId,
                        displayName,
                        error = "Internet Archive rate limit reached. Please retry shortly."
                    )
                }
                if (!resp.isSuccessful) {
                    return@withContext ProviderSearchResult(
                        providerId,
                        displayName,
                        error = "Internet Archive search failed (HTTP ${resp.code})."
                    )
                }

                val responseObj = JSONObject(resp.body).optJSONObject("response")
                val docs = responseObj?.optJSONArray("docs") ?: JSONArray()
                val numFound = responseObj?.optInt("numFound", 0) ?: 0

                // Inspect item metadata in parallel (bounded to top 8 per page to stay gentle on Archive.org)
                val maxInspect = docs.length().coerceAtMost(8)
                val tracks = coroutineScope {
                    (0 until maxInspect).mapNotNull { idx ->
                        val doc = docs.optJSONObject(idx) ?: return@mapNotNull null
                        async { resolveArchiveItem(doc) }
                    }.awaitAll().filterNotNull()
                }

                ProviderSearchResult(
                    providerId = providerId,
                    providerName = displayName,
                    tracks = tracks,
                    hasMore = (archivePage * safeLimit) < numFound
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ProviderSearchResult(
                    providerId = providerId,
                    providerName = displayName,
                    error = "Internet Archive request failed: ${e.message ?: "network error"}"
                )
            }
        }

    override suspend fun getTrackDetails(trackId: String): Track? = withContext(Dispatchers.IO) {
        val identifier = trackId.removePrefix("archive_").trim()
        if (identifier.isBlank()) return@withContext null
        try {
            val resp = http.get("$METADATA_BASE/${urlEncode(identifier)}")
            if (!resp.isSuccessful) return@withContext null
            normalizeFromMetadataJson(identifier, JSONObject(resp.body), fallbackDoc = null)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun resolveArchiveItem(doc: JSONObject): Track? {
        val identifier = doc.optString("identifier").trim()
        if (identifier.isBlank()) return null
        return try {
            val metaResp = http.get("$METADATA_BASE/${urlEncode(identifier)}")
            if (metaResp.isSuccessful) {
                normalizeFromMetadataJson(identifier, JSONObject(metaResp.body), doc)
            } else {
                normalizeFromSearchDocOnly(identifier, doc)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            normalizeFromSearchDocOnly(identifier, doc)
        }
    }

    internal fun normalizeFromMetadataJson(
        identifier: String,
        root: JSONObject,
        fallbackDoc: JSONObject?
    ): Track? {
        val metadata = root.optJSONObject("metadata")
        val title = readStringOrFirst(metadata, "title")
            .ifBlank { readStringOrFirst(fallbackDoc, "title") }
            .ifBlank { return null }
        val creator = readStringOrFirst(metadata, "creator")
            .ifBlank { readStringOrFirst(fallbackDoc, "creator") }
            .ifBlank { "Internet Archive Contributor" }
        val date = readStringOrFirst(metadata, "date")
            .ifBlank { readStringOrFirst(fallbackDoc, "date") }
        val licenseUrl = readStringOrFirst(metadata, "licenseurl")
            .ifBlank { readStringOrFirst(fallbackDoc, "licenseurl") }
        val rights = readStringOrFirst(metadata, "rights")
            .ifBlank { readStringOrFirst(fallbackDoc, "rights") }
        val collection = readStringOrFirst(metadata, "collection")
            .ifBlank { readStringOrFirst(fallbackDoc, "collection") }
            .ifBlank { "Internet Archive Audio" }

        val (rightsVerified, licenseInfo) = evaluateUsageRights(licenseUrl, rights)

        val files = root.optJSONArray("files") ?: JSONArray()
        var bestAudioName = ""
        var bestAudioFormat = "MP3"
        var bestDurationSec = 0
        var artworkUrl = "https://archive.org/services/img/${urlEncode(identifier)}"

        for (i in 0 until files.length()) {
            val fileObj = files.optJSONObject(i) ?: continue
            val name = fileObj.optString("name").trim()
            if (name.isBlank()) continue
            val lowerName = name.lowercase()
            val format = fileObj.optString("format").trim()

            if (bestAudioName.isBlank() && PREFERRED_AUDIO_EXTENSIONS.any { lowerName.endsWith(it) }) {
                bestAudioName = name
                bestAudioFormat = format.ifBlank { lowerName.substringAfterLast('.').uppercase() }
                bestDurationSec = parseDurationSeconds(fileObj.optString("length"))
            } else if (lowerName.endsWith(".mp3") && !bestAudioName.lowercase().endsWith(".mp3")) {
                bestAudioName = name
                bestAudioFormat = format.ifBlank { "MP3" }
                val dur = parseDurationSeconds(fileObj.optString("length"))
                if (dur > 0) bestDurationSec = dur
            }
            if ((lowerName.endsWith(".jpg") || lowerName.endsWith(".png")) && !lowerName.contains("_thumb")) {
                artworkUrl = "$DOWNLOAD_BASE/${urlEncode(identifier)}/${encodePathSegments(name)}"
            }
        }

        val detailsUrl = "$DETAILS_BASE/${urlEncode(identifier)}"
        val streamUrl = if (rightsVerified && bestAudioName.isNotBlank()) {
            "$DOWNLOAD_BASE/${urlEncode(identifier)}/${encodePathSegments(bestAudioName)}"
        } else {
            ""
        }

        val playbackType = when {
            rightsVerified && streamUrl.isNotBlank() -> PlaybackType.DIRECT_STREAM
            else -> PlaybackType.EXTERNAL_PLAYBACK
        }

        val note = when {
            rightsVerified && streamUrl.isNotBlank() -> licenseInfo.summary
            !rightsVerified -> "Usage rights not verified as public domain/CC. Review on Internet Archive."
            else -> "No directly streamable audio file found. Open recording on Internet Archive."
        }

        return Track(
            id = "archive_$identifier",
            title = title,
            artist = creator,
            album = collection,
            artworkUrl = artworkUrl,
            durationSec = bestDurationSec,
            year = date.take(4),
            streamOptions = if (playbackType == PlaybackType.DIRECT_STREAM) {
                listOf(StreamOption(bestAudioFormat, streamUrl))
            } else {
                emptyList()
            },
            sourceProvider = displayName,
            playbackType = playbackType,
            externalUrl = detailsUrl,
            isPlayable = playbackType == PlaybackType.DIRECT_STREAM,
            isDownloadable = rightsVerified && licenseInfo.downloadAllowed && streamUrl.isNotBlank(),
            license = licenseInfo,
            releaseDate = date.take(10),
            playbackNote = note
        )
    }

    private fun normalizeFromSearchDocOnly(identifier: String, doc: JSONObject): Track? {
        val title = readStringOrFirst(doc, "title").ifBlank { return null }
        val creator = readStringOrFirst(doc, "creator").ifBlank { "Internet Archive Contributor" }
        val date = readStringOrFirst(doc, "date")
        val licenseUrl = readStringOrFirst(doc, "licenseurl")
        val rights = readStringOrFirst(doc, "rights")
        val (_, licenseInfo) = evaluateUsageRights(licenseUrl, rights)
        return Track(
            id = "archive_$identifier",
            title = title,
            artist = creator,
            album = readStringOrFirst(doc, "collection").ifBlank { "Internet Archive" },
            artworkUrl = "https://archive.org/services/img/${urlEncode(identifier)}",
            year = date.take(4),
            sourceProvider = displayName,
            playbackType = PlaybackType.EXTERNAL_PLAYBACK,
            externalUrl = "$DETAILS_BASE/${urlEncode(identifier)}",
            isPlayable = false,
            isDownloadable = false,
            license = licenseInfo,
            releaseDate = date.take(10),
            playbackNote = "Open on Internet Archive to inspect recording files and license."
        )
    }

    private fun readStringOrFirst(obj: JSONObject?, key: String): String {
        if (obj == null || !obj.has(key)) return ""
        val value = obj.opt(key) ?: return ""
        return when (value) {
            is JSONArray -> value.optString(0).trim()
            is String -> value.trim()
            else -> value.toString().trim()
        }.takeUnless { it == "null" }.orEmpty()
    }

    private fun encodePathSegments(path: String): String =
        path.split("/").joinToString("/") { segment ->
            urlEncode(segment).replace("+", "%20")
        }
}
