package com.example.ui.components

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.music.Track
import com.example.data.music.providers.ProviderApiConfig
import com.example.ui.theme.LocalHariGlass

private val ALLOWED_YOUTUBE_EMBED_HOSTS = setOf(
    "www.youtube.com",
    "youtube.com",
    "m.youtube.com",
    "www.youtube-nocookie.com",
    "accounts.google.com",
    "consent.youtube.com"
)

/**
 * Official YouTube embedded IFrame player dialog.
 * Preserves YouTube branding, playback controls, and attribution,
 * validates the 11-character videoId strictly before rendering, and provides
 * a direct "Open in YouTube" action. Never extracts raw audio streams.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeEmbedPlayerDialog(
    track: Track,
    onDismiss: () -> Unit
) {
    val glass = LocalHariGlass.current
    val context = LocalContext.current
    val videoId = track.embedVideoId.trim()
    val validId = ProviderApiConfig.isValidYouTubeVideoId(videoId)
    val watchUrl = track.externalUrl.ifBlank {
        if (validId) "https://www.youtube.com/watch?v=$videoId" else ""
    }

    val webViewHolder = remember { arrayOfNulls<WebView>(1) }
    DisposableEffect(videoId) {
        onDispose {
            webViewHolder[0]?.let { wv ->
                wv.stopLoading()
                wv.loadUrl("about:blank")
                wv.destroy()
            }
            webViewHolder[0] = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("youtube_embed_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = glass.navFill,
            border = BorderStroke(1.dp, glass.rimTop),
            shadowElevation = 20.dp
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.SmartDisplay,
                        contentDescription = "YouTube",
                        tint = Color(0xFFFF0033),
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = glass.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${track.artist} • Official YouTube Player",
                            style = MaterialTheme.typography.bodySmall,
                            color = glass.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("close_youtube_embed")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Close player", tint = glass.textPrimary)
                    }
                }

                if (validId) {
                    val embedHtml = remember(videoId) {
                        """
                        <!DOCTYPE html>
                        <html>
                        <head>
                          <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0">
                          <style>
                            html, body { margin:0; padding:0; width:100%; height:100%; background:#000; overflow:hidden; }
                            iframe { width:100%; height:100%; border:0; }
                          </style>
                        </head>
                        <body>
                          <iframe
                            src="https://www.youtube.com/embed/$videoId?enablejsapi=1&playsinline=1&rel=0&modestbranding=0"
                            title="YouTube video player"
                            allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share"
                            referrerpolicy="strict-origin-when-cross-origin"
                            allowfullscreen>
                          </iframe>
                        </body>
                        </html>
                        """.trimIndent()
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black)
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.mediaPlaybackRequiresUserGesture = false
                                    settings.allowFileAccess = false
                                    settings.allowContentAccess = false
                                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                    webChromeClient = WebChromeClient()
                                    webViewClient = object : WebViewClient() {
                                        override fun shouldOverrideUrlLoading(
                                            view: WebView?,
                                            request: WebResourceRequest?
                                        ): Boolean {
                                            val uri = request?.url ?: return true
                                            val scheme = uri.scheme?.lowercase()
                                            val host = uri.host?.lowercase().orEmpty()
                                            if (scheme == "https" && ALLOWED_YOUTUBE_EMBED_HOSTS.contains(host)) {
                                                // If user clicks YouTube logo/watch link inside iframe, open externally
                                                if (uri.path?.startsWith("/watch") == true) {
                                                    ProviderApiConfig.openSafeExternalUrl(ctx, uri.toString())
                                                    return true
                                                }
                                                return false
                                            }
                                            if (ProviderApiConfig.isSafeExternalUrl(uri.toString())) {
                                                ProviderApiConfig.openSafeExternalUrl(ctx, uri.toString())
                                            }
                                            return true
                                        }
                                    }
                                    loadDataWithBaseURL(
                                        "https://www.youtube.com",
                                        embedHtml,
                                        "text/html",
                                        "UTF-8",
                                        null
                                    )
                                    webViewHolder[0] = this
                                }
                            },
                            modifier = Modifier.matchParentSize()
                        )
                    }
                } else {
                    Text(
                        text = "Unable to embed this YouTube video (invalid video identifier).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (ProviderApiConfig.isSafeExternalUrl(watchUrl)) {
                        Button(
                            onClick = { ProviderApiConfig.openSafeExternalUrl(context, watchUrl) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFCC0000),
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("open_in_youtube_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Open in YouTube", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
