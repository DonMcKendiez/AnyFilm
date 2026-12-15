package com.example.ui.screens.downloader

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.tools.YtDlpEngine

private data class BrowserBookmark(val label: String, val url: String)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeWebBrowserDialog(
    initialUrl: String = "https://m.youtube.com",
    platformTitle: String = "YouTube Browser",
    onDownloadDetectedUrl: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var currentUrl by remember { mutableStateOf(initialUrl) }
    var pageTitle by remember { mutableStateOf(platformTitle) }
    var progress by remember { mutableIntStateOf(0) }
    var cookiesActive by remember { mutableStateOf(YtDlpEngine.hasCookiesForUrl(initialUrl)) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val bookmarks = remember {
        listOf(
            BrowserBookmark("YouTube", "https://m.youtube.com"),
            BrowserBookmark("Shorts", "https://m.youtube.com/shorts"),
            BrowserBookmark("YT Music", "https://music.youtube.com"),
            BrowserBookmark("Instagram", "https://www.instagram.com"),
            BrowserBookmark("TikTok", "https://www.tiktok.com"),
            BrowserBookmark("Facebook", "https://m.facebook.com")
        )
    }

    BackHandler {
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            onDismiss()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            topBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 4.dp
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = {
                                val wv = webViewRef
                                if (wv != null && wv.canGoBack()) wv.goBack() else onDismiss()
                            }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = pageTitle,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (cookiesActive) {
                                        Surface(
                                            shape = CircleShape,
                                            color = Color(0xFF1DB954).copy(alpha = 0.2f)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Icon(
                                                    Icons.Filled.CheckCircle,
                                                    contentDescription = "Session Cookies Active",
                                                    tint = Color(0xFF1DB954),
                                                    modifier = Modifier.size(11.dp)
                                                )
                                                Text(
                                                    "Cookies",
                                                    fontSize = 9.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color(0xFF1DB954)
                                                )
                                            }
                                        }
                                    }
                                }
                                Text(
                                    text = currentUrl,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { webViewRef?.reload() }) {
                                Icon(Icons.Filled.Refresh, contentDescription = "Reload")
                            }
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.Filled.Close, contentDescription = "Close Browser")
                            }
                        }

                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(bookmarks, key = { it.label }) { bm ->
                                val selected = currentUrl.contains(
                                    bm.url.removePrefix("https://").removePrefix("m.").removePrefix("www."),
                                    ignoreCase = true
                                )
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        currentUrl = bm.url
                                        webViewRef?.loadUrl(bm.url)
                                    },
                                    label = { Text(bm.label, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) },
                                    shape = CircleShape
                                )
                            }
                        }

                        if (progress in 1..99) {
                            LinearProgressIndicator(
                                progress = { progress / 100f },
                                modifier = Modifier.fillMaxWidth().height(2.dp)
                            )
                        }
                    }
                }
            },
            floatingActionButton = {
                ExtendedFloatingActionButton(
                    onClick = {
                        runCatching { CookieManager.getInstance().flush() }
                        onDownloadDetectedUrl(currentUrl)
                    },
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White,
                    icon = { Icon(Icons.Filled.Download, contentDescription = "Download") },
                    text = { Text("Extract & Download", fontWeight = FontWeight.Bold) },
                    modifier = Modifier.testTag("yt_browser_download_fab")
                )
            }
        ) { innerPadding ->
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        val cm = CookieManager.getInstance()
                        cm.setAcceptCookie(true)
                        cm.setAcceptThirdPartyCookies(this, true)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true

                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val next = request?.url?.toString().orEmpty()
                                if (next.startsWith("http://") || next.startsWith("https://")) {
                                    currentUrl = next
                                    cookiesActive = YtDlpEngine.hasCookiesForUrl(next)
                                    return false
                                }
                                return true
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                runCatching { CookieManager.getInstance().flush() }
                                if (!url.isNullOrBlank()) {
                                    currentUrl = url
                                    cookiesActive = YtDlpEngine.hasCookiesForUrl(url)
                                }
                                pageTitle = view?.title?.ifBlank { platformTitle } ?: platformTitle
                            }
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                            }
                        }

                        loadUrl(initialUrl)
                        webViewRef = this
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
        }
    }
}
