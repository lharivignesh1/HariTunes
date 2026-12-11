package com.example.data.music

enum class MusicSource(val id: String, val displayName: String) {
    ALL("all", "All"),
    JIOSAAVN("jiosaavn", "JioSaavn"),
    AUDIUS("audius", "Audius"),
    JAMENDO("jamendo", "Jamendo"),
    SPOTIFY("spotify", "Spotify"),
    YOUTUBE("youtube", "YouTube"),
    INTERNET_ARCHIVE("internet_archive", "Internet Archive")
}

enum class PlaybackType(val wireValue: String, val badgeLabel: String) {
    DIRECT_STREAM("direct_stream", "Direct Stream"),
    EMBEDDED_PLAYER("embedded_player", "YouTube Player"),
    EXTERNAL_PLAYBACK("external_playback", "Open External"),
    UNAVAILABLE("unavailable", "Unavailable")
}

data class TrackLicenseInfo(
    val name: String = "",
    val url: String = "",
    val commercialAllowed: Boolean = false,
    val attributionRequired: Boolean = false,
    val shareAlike: Boolean = false,
    val noDerivatives: Boolean = false,
    val downloadAllowed: Boolean = false,
    val summary: String = ""
)

data class ProviderStatus(
    val id: String,
    val name: String,
    val category: String,
    val enabled: Boolean = true,
    val configured: Boolean,
    val requiresCredentials: Boolean,
    val requiresUserAuth: Boolean = false,
    val authenticated: Boolean = false,
    val playbackCapability: String,
    val statusDetail: String
)

data class MusicBrainzMetadata(
    val recordingMbid: String = "",
    val artistMbid: String = "",
    val releaseMbid: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val releaseDate: String = "",
    val country: String = "",
    val disambiguation: String = "",
    val genres: List<String> = emptyList()
)

data class StreamOption(
    val quality: String,
    val url: String
)

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val artworkUrl: String = "",
    val artworkVariants: Map<String, String> = emptyMap(),
    val durationSec: Int = 0,
    val language: String = "",
    val year: String = "",
    val streamOptions: List<StreamOption> = emptyList(),
    val hasLyrics: Boolean = false,
    val playCount: Long = 0L,
    val explicitContent: Boolean = false,
    val localUri: String? = null,
    val sourceProvider: String = "JioSaavn",
    val playbackType: PlaybackType = PlaybackType.DIRECT_STREAM,
    val externalUrl: String = "",
    val isPlayable: Boolean = true,
    val isDownloadable: Boolean = false,
    val license: TrackLicenseInfo? = null,
    val releaseDate: String = "",
    val embedVideoId: String = "",
    val musicBrainzId: String = "",
    val playbackNote: String = ""
) {
    val isLocal: Boolean get() = !localUri.isNullOrBlank()
    val availableQualities: List<String> get() = streamOptions.map { it.quality }.distinct()
    val canStreamInApp: Boolean
        get() = isLocal || (playbackType == PlaybackType.DIRECT_STREAM && isPlayable && streamOptions.isNotEmpty())
}

data class SyncedLyricLine(
    val timestampMs: Long,
    val text: String
)

data class LyricsResult(
    val songId: String,
    val lyrics: String,
    val copyright: String = "",
    val snippet: String = "",
    val lines: List<String> = emptyList(),
    val syncedLines: List<SyncedLyricLine> = emptyList(),
    val isTimeSynced: Boolean = false,
    val sourceLabel: String = "",
    val available: Boolean = false,
    val message: String? = null
)

data class RecommendationResult(
    val tracks: List<Track>,
    val sourceLabel: String,
    val fromProviderSuggestions: Boolean
)

data class PodcastShow(
    val id: String,
    val title: String,
    val author: String,
    val artworkUrl: String,
    val feedUrl: String,
    val genre: String,
    val episodeCount: Int = 0
)

data class PodcastEpisode(
    val id: String,
    val showTitle: String,
    val title: String,
    val description: String,
    val audioUrl: String,
    val artworkUrl: String,
    val durationSec: Int,
    val pubDate: String
) {
    fun toPlayableTrack(): Track = Track(
        id = "pod_$id",
        title = title,
        artist = showTitle,
        album = "Podcast • $pubDate",
        artworkUrl = artworkUrl,
        durationSec = durationSec,
        language = "Podcast",
        year = pubDate.take(16),
        streamOptions = listOf(StreamOption("Stream", audioUrl)),
        sourceProvider = "Podcast RSS"
    )
}

data class ApiHealthStatus(
    val activeEndpoint: String = "Primary",
    val primaryHealthy: Boolean = true,
    val fallbackHealthy: Boolean = true,
    val networkConnected: Boolean = true,
    val lastLatencyMs: Long = 0L,
    val lastError: String? = null
)

data class CuratedArtist(
    val name: String,
    val subtitle: String,
    val query: String,
    val language: String,
    val accentHex: Long
)

data class ExploreCategory(
    val id: String,
    val title: String,
    val subtitle: String,
    val query: String,
    val accentHex: Long
)

interface MusicProvider {
    val providerName: String
    suspend fun searchSongs(query: String, limit: Int = 20): Result<List<Track>>
    suspend fun fetchSongDetails(songId: String): Result<Track?>
    suspend fun fetchRecommendations(currentTrack: Track, limit: Int = 15): Result<RecommendationResult>
    suspend fun fetchLyrics(songId: String): Result<LyricsResult>
    suspend fun fetchCategorySongs(query: String, limit: Int = 15): Result<List<Track>>
}

data class LanguageHomeConfig(
    val language: String,
    val artistSectionTitle: String,
    val artistSectionSubtitle: String,
    val trendingQuery: String,
    val newReleasesQuery: String,
    val topChartsQuery: String,
    val madeForYouQuery: String,
    val dailyMixQuery: String,
    val artists: List<CuratedArtist>
)

object HariCatalog {
    val regionalLanguages = listOf(
        "Tamil", "Telugu", "Hindi", "Malayalam", "Kannada",
        "Punjabi", "Bengali", "Marathi", "English"
    )

    val tamilLegends = listOf(
        CuratedArtist("Anirudh Ravichander", "Rockstar • Tamil Hits", "Anirudh Ravichander Tamil", "Tamil", 0xFF8B5CF6),
        CuratedArtist("A.R. Rahman", "Mozart of Madras", "A.R. Rahman Tamil", "Tamil", 0xFFE5B85C),
        CuratedArtist("Sai Abhyankkar", "Viral Indie Sensation", "Sai Abhyankkar", "Tamil", 0xFF38BDF8),
        CuratedArtist("Yuvan Shankar Raja", "King of BGM", "Yuvan Shankar Raja Tamil", "Tamil", 0xFFEC4899),
        CuratedArtist("Harris Jayaraj", "Melodic Electronic", "Harris Jayaraj Tamil", "Tamil", 0xFF10B981),
        CuratedArtist("Santhosh Narayanan", "Indie & Folk Fusion", "Santhosh Narayanan Tamil", "Tamil", 0xFFF97316),
        CuratedArtist("G.V. Prakash Kumar", "Soulful & Mass Hits", "G.V. Prakash Kumar Tamil", "Tamil", 0xFF6366F1),
        CuratedArtist("Ilaiyaraaja", "Isaignani Classics", "Ilaiyaraaja Tamil", "Tamil", 0xFFD97706),
        CuratedArtist("Sid Sriram", "Velvet Vocals", "Sid Sriram Tamil", "Tamil", 0xFF14B8A6),
        CuratedArtist("D. Imman", "Heartfelt Melodies", "D. Imman Tamil", "Tamil", 0xFFEF4444)
    )

    private val languageConfigs: Map<String, LanguageHomeConfig> = mapOf(
        "tamil" to LanguageHomeConfig(
            language = "Tamil",
            artistSectionTitle = "Tamil Music Legends",
            artistSectionSubtitle = "Tap any Tamil composer for live tracks",
            trendingQuery = "Tamil trending hits",
            newReleasesQuery = "latest Tamil songs 2025",
            topChartsQuery = "top Tamil melody hits",
            madeForYouQuery = "Anirudh A.R. Rahman Tamil hits",
            dailyMixQuery = "Sai Abhyankkar Yuvan Harris Tamil",
            artists = tamilLegends
        ),
        "telugu" to LanguageHomeConfig(
            language = "Telugu",
            artistSectionTitle = "Telugu Music Icons",
            artistSectionSubtitle = "Tollywood hitmakers & velvet vocals",
            trendingQuery = "Telugu trending hits",
            newReleasesQuery = "latest Telugu songs 2025",
            topChartsQuery = "top Telugu melody hits",
            madeForYouQuery = "Devi Sri Prasad Thaman Telugu hits",
            dailyMixQuery = "Sid Sriram Hesham Telugu melody",
            artists = listOf(
                CuratedArtist("Devi Sri Prasad", "Rockstar DSP • Tollywood", "Devi Sri Prasad Telugu", "Telugu", 0xFFF97316),
                CuratedArtist("Thaman S", "Mass & Melody Beats", "Thaman S Telugu", "Telugu", 0xFF8B5CF6),
                CuratedArtist("Sid Sriram", "Soulful Telugu Vocals", "Sid Sriram Telugu", "Telugu", 0xFF14B8A6),
                CuratedArtist("M.M. Keeravani", "Oscar Winning Maestro", "M.M. Keeravani Telugu", "Telugu", 0xFFE5B85C),
                CuratedArtist("Hesham Abdul Wahab", "Dreamy Melodies", "Hesham Abdul Wahab Telugu", "Telugu", 0xFF38BDF8),
                CuratedArtist("Anirudh Ravichander", "Pan-India Anthems", "Anirudh Telugu songs", "Telugu", 0xFFEC4899),
                CuratedArtist("Armaan Malik", "Romantic Chartbusters", "Armaan Malik Telugu", "Telugu", 0xFF6366F1),
                CuratedArtist("Shreya Ghoshal", "Timeless Melody Queen", "Shreya Ghoshal Telugu", "Telugu", 0xFF10B981)
            )
        ),
        "hindi" to LanguageHomeConfig(
            language = "Hindi",
            artistSectionTitle = "Hindi Chart Toppers",
            artistSectionSubtitle = "Bollywood voices & iconic composers",
            trendingQuery = "Hindi Bollywood trending hits",
            newReleasesQuery = "latest Hindi Bollywood songs 2025",
            topChartsQuery = "top Hindi romantic hits",
            madeForYouQuery = "Arijit Singh Pritam Hindi hits",
            dailyMixQuery = "Shreya Ghoshal Atif Aslam Hindi melody",
            artists = listOf(
                CuratedArtist("Arijit Singh", "Voice of a Generation", "Arijit Singh Hindi", "Hindi", 0xFF8B5CF6),
                CuratedArtist("Pritam", "Bollywood Hit Machine", "Pritam Hindi songs", "Hindi", 0xFF38BDF8),
                CuratedArtist("A.R. Rahman", "Timeless Hindi Classics", "A.R. Rahman Hindi", "Hindi", 0xFFE5B85C),
                CuratedArtist("Shreya Ghoshal", "Golden Voice of India", "Shreya Ghoshal Hindi", "Hindi", 0xFFEC4899),
                CuratedArtist("Vishal-Shekhar", "Dance & Soul Anthems", "Vishal Shekhar Hindi", "Hindi", 0xFFF97316),
                CuratedArtist("Atif Aslam", "Evergreen Romance", "Atif Aslam Hindi", "Hindi", 0xFF10B981),
                CuratedArtist("Sachin-Jigar", "Modern Bollywood Sound", "Sachin Jigar Hindi", "Hindi", 0xFF6366F1),
                CuratedArtist("Jubin Nautiyal", "Deep Melodic Hits", "Jubin Nautiyal Hindi", "Hindi", 0xFF14B8A6)
            )
        ),
        "malayalam" to LanguageHomeConfig(
            language = "Malayalam",
            artistSectionTitle = "Malayalam Melody Makers",
            artistSectionSubtitle = "Mollywood indie & acoustic gems",
            trendingQuery = "Malayalam trending hits",
            newReleasesQuery = "latest Malayalam songs 2025",
            topChartsQuery = "top Malayalam melody hits",
            madeForYouQuery = "Sushin Shyam Hesham Malayalam hits",
            dailyMixQuery = "Shaan Rahman Vineeth Sreenivasan Malayalam",
            artists = listOf(
                CuratedArtist("Sushin Shyam", "Sonic Visionary", "Sushin Shyam Malayalam", "Malayalam", 0xFF8B5CF6),
                CuratedArtist("Hesham Abdul Wahab", "Hridayam Melodies", "Hesham Abdul Wahab Malayalam", "Malayalam", 0xFF38BDF8),
                CuratedArtist("Shaan Rahman", "Feel-Good Classics", "Shaan Rahman Malayalam", "Malayalam", 0xFF10B981),
                CuratedArtist("Gopi Sundar", "Soul & Mass Hits", "Gopi Sundar Malayalam", "Malayalam", 0xFFF97316),
                CuratedArtist("Vineeth Sreenivasan", "Heartfelt Vocals", "Vineeth Sreenivasan Malayalam", "Malayalam", 0xFFEC4899),
                CuratedArtist("K.S. Chithra", "Nightingale of South", "K.S. Chithra Malayalam", "Malayalam", 0xFFE5B85C),
                CuratedArtist("Sithara Krishnakumar", "Contemporary Soul", "Sithara Krishnakumar Malayalam", "Malayalam", 0xFF14B8A6),
                CuratedArtist("Vidyasagar", "Evergreen Maestro", "Vidyasagar Malayalam", "Malayalam", 0xFF6366F1)
            )
        ),
        "kannada" to LanguageHomeConfig(
            language = "Kannada",
            artistSectionTitle = "Kannada Music Stars",
            artistSectionSubtitle = "Sandalwood melodies & blockbusters",
            trendingQuery = "Kannada trending hits",
            newReleasesQuery = "latest Kannada songs 2025",
            topChartsQuery = "top Kannada melody hits",
            madeForYouQuery = "Arjun Janya Sanjith Hegde Kannada hits",
            dailyMixQuery = "Vijay Prakash Sonu Nigam Kannada melody",
            artists = listOf(
                CuratedArtist("Arjun Janya", "Magic Composer", "Arjun Janya Kannada", "Kannada", 0xFF8B5CF6),
                CuratedArtist("Sanjith Hegde", "Fresh Indie Vocals", "Sanjith Hegde Kannada", "Kannada", 0xFF38BDF8),
                CuratedArtist("Vijay Prakash", "Powerhouse Voice", "Vijay Prakash Kannada", "Kannada", 0xFFE5B85C),
                CuratedArtist("Ajaneesh Loknath", "Kantara & Folk Beats", "Ajaneesh Loknath Kannada", "Kannada", 0xFFF97316),
                CuratedArtist("Sonu Nigam", "Kannada Romantic Gold", "Sonu Nigam Kannada", "Kannada", 0xFFEC4899),
                CuratedArtist("Raghu Dixit", "Contemporary Folk", "Raghu Dixit Kannada", "Kannada", 0xFF10B981),
                CuratedArtist("Charan Raj", "Indie Cinema Sound", "Charan Raj Kannada", "Kannada", 0xFF6366F1),
                CuratedArtist("Shreya Ghoshal", "Melodic Treasures", "Shreya Ghoshal Kannada", "Kannada", 0xFF14B8A6)
            )
        ),
        "punjabi" to LanguageHomeConfig(
            language = "Punjabi",
            artistSectionTitle = "Punjabi Hitmakers",
            artistSectionSubtitle = "Global Punjabi pop, hip-hop & bhangra",
            trendingQuery = "Punjabi trending hits",
            newReleasesQuery = "latest Punjabi songs 2025",
            topChartsQuery = "top Punjabi party hits",
            madeForYouQuery = "Diljit Dosanjh Karan Aujla Punjabi hits",
            dailyMixQuery = "AP Dhillon Shubh B Praak Punjabi",
            artists = listOf(
                CuratedArtist("Diljit Dosanjh", "Global Punjabi Icon", "Diljit Dosanjh Punjabi", "Punjabi", 0xFFE5B85C),
                CuratedArtist("Karan Aujla", "Chart-Topping Lyricist", "Karan Aujla Punjabi", "Punjabi", 0xFF8B5CF6),
                CuratedArtist("AP Dhillon", "Synth-Pop & Hip-Hop", "AP Dhillon Punjabi", "Punjabi", 0xFF38BDF8),
                CuratedArtist("Sidhu Moose Wala", "Legendary Hip-Hop", "Sidhu Moose Wala Punjabi", "Punjabi", 0xFFEF4444),
                CuratedArtist("Shubh", "Street Anthems", "Shubh Punjabi songs", "Punjabi", 0xFFF97316),
                CuratedArtist("B Praak", "Soulful Heartbreak", "B Praak Punjabi", "Punjabi", 0xFFEC4899),
                CuratedArtist("Guru Randhawa", "Dance Floor Hits", "Guru Randhawa Punjabi", "Punjabi", 0xFF10B981),
                CuratedArtist("Harrdy Sandhu", "Pop & Club Bangers", "Harrdy Sandhu Punjabi", "Punjabi", 0xFF6366F1)
            )
        ),
        "bengali" to LanguageHomeConfig(
            language = "Bengali",
            artistSectionTitle = "Bengali Soul & Icons",
            artistSectionSubtitle = "Modern Bangla film & indie melodies",
            trendingQuery = "Bengali trending songs",
            newReleasesQuery = "latest Bengali songs 2025",
            topChartsQuery = "top Bengali romantic hits",
            madeForYouQuery = "Arijit Singh Anupam Roy Bengali hits",
            dailyMixQuery = "Shreya Ghoshal Jeet Gannguli Bengali",
            artists = listOf(
                CuratedArtist("Arijit Singh", "Soul of Bangla Film", "Arijit Singh Bengali", "Bengali", 0xFF8B5CF6),
                CuratedArtist("Anupam Roy", "Poetic Indie Rock", "Anupam Roy Bengali", "Bengali", 0xFF38BDF8),
                CuratedArtist("Shreya Ghoshal", "Bengali Melody Classics", "Shreya Ghoshal Bengali", "Bengali", 0xFFEC4899),
                CuratedArtist("Jeet Gannguli", "Romantic Blockbusters", "Jeet Gannguli Bengali", "Bengali", 0xFFE5B85C),
                CuratedArtist("Rupam Islam", "Bangla Rock Pioneer", "Rupam Islam Bengali", "Bengali", 0xFFF97316),
                CuratedArtist("Iman Chakraborty", "Folk & Modern Voice", "Iman Chakraborty Bengali", "Bengali", 0xFF10B981),
                CuratedArtist("Lagnajita Chakraborty", "Soothing Acoustic", "Lagnajita Chakraborty Bengali", "Bengali", 0xFF14B8A6),
                CuratedArtist("Nachiketa", "Timeless Storytelling", "Nachiketa Bengali", "Bengali", 0xFF6366F1)
            )
        ),
        "marathi" to LanguageHomeConfig(
            language = "Marathi",
            artistSectionTitle = "Marathi Music Maestros",
            artistSectionSubtitle = "Sairat anthems, folk & Marathi melodies",
            trendingQuery = "Marathi trending hits",
            newReleasesQuery = "latest Marathi songs 2025",
            topChartsQuery = "top Marathi romantic hits",
            madeForYouQuery = "Ajay Atul Marathi hits",
            dailyMixQuery = "Avadhoot Gupte Shankar Mahadevan Marathi",
            artists = listOf(
                CuratedArtist("Ajay-Atul", "Symphonic Duo", "Ajay Atul Marathi", "Marathi", 0xFFE5B85C),
                CuratedArtist("Avadhoot Gupte", "Energetic & Soulful", "Avadhoot Gupte Marathi", "Marathi", 0xFF8B5CF6),
                CuratedArtist("Shreya Ghoshal", "Marathi Melodies", "Shreya Ghoshal Marathi", "Marathi", 0xFFEC4899),
                CuratedArtist("Shankar Mahadevan", "Classical & Power", "Shankar Mahadevan Marathi", "Marathi", 0xFF38BDF8),
                CuratedArtist("Adarsh Shinde", "Folk & Mass Energy", "Adarsh Shinde Marathi", "Marathi", 0xFFF97316),
                CuratedArtist("Bela Shende", "Graceful Vocals", "Bela Shende Marathi", "Marathi", 0xFF10B981),
                CuratedArtist("Swapnil Bandodkar", "Evergreen Romance", "Swapnil Bandodkar Marathi", "Marathi", 0xFF14B8A6),
                CuratedArtist("Kaushal Inamdar", "Contemporary Marathi", "Kaushal Inamdar Marathi", "Marathi", 0xFF6366F1)
            )
        ),
        "english" to LanguageHomeConfig(
            language = "English",
            artistSectionTitle = "Global English Icons",
            artistSectionSubtitle = "International pop, R&B & stadium anthems",
            trendingQuery = "English pop trending hits",
            newReleasesQuery = "latest English pop songs 2025",
            topChartsQuery = "top English billboard hits",
            madeForYouQuery = "The Weeknd Coldplay Dua Lipa hits",
            dailyMixQuery = "Ed Sheeran Taylor Swift Bruno Mars hits",
            artists = listOf(
                CuratedArtist("The Weeknd", "Midnight Synth & R&B", "The Weeknd", "English", 0xFFEC4899),
                CuratedArtist("Taylor Swift", "Global Pop Storyteller", "Taylor Swift", "English", 0xFF8B5CF6),
                CuratedArtist("Coldplay", "Euphoric Stadium Rock", "Coldplay", "English", 0xFF38BDF8),
                CuratedArtist("Ed Sheeran", "Acoustic Pop Anthems", "Ed Sheeran", "English", 0xFFF97316),
                CuratedArtist("Dua Lipa", "Future Disco Pop", "Dua Lipa", "English", 0xFF6366F1),
                CuratedArtist("Billie Eilish", "Atmospheric Alt-Pop", "Billie Eilish", "English", 0xFF10B981),
                CuratedArtist("Bruno Mars", "Retro Funk & Soul", "Bruno Mars", "English", 0xFFE5B85C),
                CuratedArtist("Imagine Dragons", "High-Energy Anthems", "Imagine Dragons", "English", 0xFF14B8A6)
            )
        )
    )

    fun homeConfigForLanguage(language: String): LanguageHomeConfig {
        val key = language.trim().lowercase()
        return languageConfigs[key] ?: LanguageHomeConfig(
            language = language.ifBlank { "Tamil" },
            artistSectionTitle = "$language Music Icons",
            artistSectionSubtitle = "Top voices & composers in $language",
            trendingQuery = "$language trending hits",
            newReleasesQuery = "latest $language songs 2025",
            topChartsQuery = "top $language hits",
            madeForYouQuery = "best $language melody hits",
            dailyMixQuery = "$language evergreen hits",
            artists = tamilLegends
        )
    }

    val exploreCategories = listOf(
        ExploreCategory("trending", "Trending Now", "Viral hits across India & Global", "Tamil Trending Hits 2025", 0xFF8B5CF6),
        ExploreCategory("charts", "Top Charts", "Most streamed songs right now", "Top Hits Tamil Hindi", 0xFF38BDF8),
        ExploreCategory("new_releases", "New Releases", "Fresh drops this week", "Latest Tamil Songs 2025", 0xFFE5B85C),
        ExploreCategory("romantic", "Romantic", "Love melodies & heartbeats", "Tamil Romantic Melodies", 0xFFEC4899),
        ExploreCategory("workout", "Workout Energy", "High-BPM beast mode", "Tamil Mass Gym Workout Songs", 0xFFF97316),
        ExploreCategory("party", "Party Anthems", "Dance floor bangers", "Tamil Kuthu Party Hits", 0xFFA855F7),
        ExploreCategory("sad", "Heartbreak & Sad", "Deep emotional tracks", "Tamil Sad Melodies", 0xFF64748B),
        ExploreCategory("focus", "Focus & Study", "Calm instrumental & acoustic", "Instrumental Chill Piano Focus", 0xFF06B6D4),
        ExploreCategory("relax", "Relaxation", "Unwind & late-night vibes", "A.R. Rahman Night Melody", 0xFF10B981),
        ExploreCategory("devotional", "Devotional", "Sacred & spiritual chants", "Tamil Devotional Songs", 0xFFD97706),
        ExploreCategory("classical", "Classical", "Carnatic & Hindustani gems", "Carnatic Classical Vocal", 0xFFCA8A04),
        ExploreCategory("decades_90s", "90s & 2000s Gold", "Timeless evergreen nostalgia", "90s Tamil Evergreen Hits", 0xFF6366F1)
    )
}
