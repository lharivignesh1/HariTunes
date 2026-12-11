package com.example.player

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private const val HOLDER_TAG = "HariPlayerHolder"
private const val AUDIO_CACHE_MAX_BYTES = 64L * 1024L * 1024L // 64 MB LRU stream cache

/**
 * Holds a single persistent ExoPlayer instance across the application lifecycle
 * with tuned streaming buffers and an LRU disk cache so original audio streams
 * start quickly and play smoothly without network stutter or seek lag.
 */
object HariPlayerHolder {
    @Volatile
    private var player: ExoPlayer? = null

    @Volatile
    private var audioCache: SimpleCache? = null

    private val cacheLock = Any()

    /**
     * Initializes SimpleCache + StandaloneDatabaseProvider strictly on Dispatchers.IO
     * so disk/SQLite work never blocks MainActivity's initial SurfaceSyncGroup frame.
     */
    @OptIn(UnstableApi::class)
    suspend fun warmCacheOnIo(context: Context) = withContext(Dispatchers.IO) {
        if (audioCache != null) return@withContext
        val appContext = context.applicationContext
        synchronized(cacheLock) {
            if (audioCache == null) {
                try {
                    val cacheDir = File(appContext.cacheDir, "hari_audio_stream_cache")
                    if (!cacheDir.exists()) cacheDir.mkdirs()
                    audioCache = SimpleCache(
                        cacheDir,
                        LeastRecentlyUsedCacheEvictor(AUDIO_CACHE_MAX_BYTES),
                        StandaloneDatabaseProvider(appContext)
                    )
                } catch (e: Exception) {
                    Log.w(HOLDER_TAG, "Skipping disk audio cache warmup: ${e.message}")
                }
            }
        }
    }

    @OptIn(UnstableApi::class)
    fun getOrCreatePlayer(context: Context): ExoPlayer {
        return player ?: synchronized(this) {
            player ?: buildTunedPlayer(context.applicationContext).also { player = it }
        }
    }

    @OptIn(UnstableApi::class)
    private fun buildTunedPlayer(appContext: Context): ExoPlayer {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 25_000,
                /* maxBufferMs = */ 60_000,
                /* bufferForPlaybackMs = */ 1_200,
                /* bufferForPlaybackAfterRebufferMs = */ 2_500
            )
            .setBackBuffer(/* backBufferDurationMs = */ 10_000, /* retainBackBufferFromKeyframe = */ true)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("HariTunes-Android/1.0")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(12_000)
            .setReadTimeoutMs(20_000)

        val upstreamFactory = DefaultDataSource.Factory(appContext, httpFactory)

        val warmedCache = audioCache
        val mediaSourceFactory = if (warmedCache != null) {
            try {
                val cacheDataSourceFactory = CacheDataSource.Factory()
                    .setCache(warmedCache)
                    .setUpstreamDataSourceFactory(upstreamFactory)
                    .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                DefaultMediaSourceFactory(appContext)
                    .setDataSourceFactory(cacheDataSourceFactory)
            } catch (e: Exception) {
                Log.w(HOLDER_TAG, "Falling back to uncached stream source: ${e.message}")
                DefaultMediaSourceFactory(appContext)
                    .setDataSourceFactory(upstreamFactory)
            }
        } else {
            DefaultMediaSourceFactory(appContext)
                .setDataSourceFactory(upstreamFactory)
        }

        return ExoPlayer.Builder(appContext)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
    }

    fun getExistingPlayer(): ExoPlayer? = player

    @OptIn(UnstableApi::class)
    fun release() {
        synchronized(this) {
            player?.release()
            player = null
            try {
                audioCache?.release()
            } catch (_: Exception) {
            }
            audioCache = null
        }
    }
}
