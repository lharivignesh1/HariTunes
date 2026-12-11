package com.example.data.music.providers

import com.example.data.music.MusicSource
import com.example.data.music.ProviderStatus
import com.example.data.music.Track
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class ProviderHttpResponse(
    val code: Int,
    val body: String,
    val headers: Map<String, String> = emptyMap()
) {
    val isSuccessful: Boolean get() = code in 200..299
    val isRateLimited: Boolean get() = code == 429 || code == 503
}

interface ProviderHttpClient {
    suspend fun get(url: String, headers: Map<String, String> = emptyMap()): ProviderHttpResponse
    suspend fun postForm(
        url: String,
        formFields: Map<String, String>,
        headers: Map<String, String> = emptyMap()
    ): ProviderHttpResponse
}

class OkHttpProviderClient(
    providedClient: OkHttpClient? = null
) : ProviderHttpClient {

    private val client: OkHttpClient by lazy { providedClient ?: defaultClient() }

    companion object {
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    override suspend fun get(
        url: String,
        headers: Map<String, String>
    ): ProviderHttpResponse = suspendCancellableCoroutine { cont ->
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", ProviderApiConfig.USER_AGENT)
        headers.forEach { (k, v) -> builder.header(k, v) }

        val call = client.newCall(builder.build())
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { resp ->
                    val headerMap = mutableMapOf<String, String>()
                    for (i in 0 until resp.headers.size) {
                        headerMap[resp.headers.name(i).lowercase()] = resp.headers.value(i)
                    }
                    val bodyStr = try {
                        resp.body?.string().orEmpty()
                    } catch (_: Exception) {
                        ""
                    }
                    if (cont.isActive) {
                        cont.resume(ProviderHttpResponse(resp.code, bodyStr, headerMap))
                    }
                }
            }
        })
    }

    override suspend fun postForm(
        url: String,
        formFields: Map<String, String>,
        headers: Map<String, String>
    ): ProviderHttpResponse = suspendCancellableCoroutine { cont ->
        val formBuilder = FormBody.Builder()
        formFields.forEach { (k, v) -> formBuilder.add(k, v) }

        val reqBuilder = Request.Builder()
            .url(url)
            .post(formBuilder.build())
            .header("Accept", "application/json")
            .header("User-Agent", ProviderApiConfig.USER_AGENT)
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }

        val call = client.newCall(reqBuilder.build())
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { resp ->
                    val headerMap = mutableMapOf<String, String>()
                    for (i in 0 until resp.headers.size) {
                        headerMap[resp.headers.name(i).lowercase()] = resp.headers.value(i)
                    }
                    val bodyStr = try {
                        resp.body?.string().orEmpty()
                    } catch (_: Exception) {
                        ""
                    }
                    if (cont.isActive) {
                        cont.resume(ProviderHttpResponse(resp.code, bodyStr, headerMap))
                    }
                }
            }
        })
    }
}

data class ProviderSearchResult(
    val providerId: String,
    val providerName: String,
    val tracks: List<Track> = emptyList(),
    val hasMore: Boolean = false,
    val notice: String? = null,
    val error: String? = null
)

interface MusicSourceProvider {
    val providerId: String
    val displayName: String
    val source: MusicSource
    val isConfigured: Boolean
    fun getStatus(): ProviderStatus
    suspend fun searchTracks(query: String, limit: Int = 15, page: Int = 0): ProviderSearchResult
    suspend fun getTrackDetails(trackId: String): Track?
}

internal fun urlEncode(value: String): String = URLEncoder.encode(value, "UTF-8")
