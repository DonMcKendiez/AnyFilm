package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.viewmodel.MovieViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import org.json.JSONArray
import org.json.JSONObject

private class DmxPlayNativeBridge(
    private val viewModel: MovieViewModel,
    private val isDarkTheme: Boolean,
    private val onOpenExternal: (String) -> Unit
) {
    @JavascriptInterface
    fun getAuthProfileJson(): String {
        val user = Firebase.auth.currentUser ?: return "{}"
        val profile = viewModel.cloudUserProfile
        val json = JSONObject()
        json.put("uid", user.uid)
        json.put("displayName", profile?.displayName ?: user.displayName ?: "DMXplay+ User")
        json.put("email", profile?.email ?: user.email ?: "")
        json.put("photoUrl", profile?.photoUrl ?: user.photoUrl?.toString() ?: "")
        json.put("activeProvider", viewModel.activeProvider)
        json.put("defaultStreamQuality", viewModel.defaultStreamQuality)
        json.put("localIso", viewModel.customCountryIso)
        json.put("themeMode", if (isDarkTheme) "dark" else "light")
        return json.toString()
    }

    @JavascriptInterface
    fun getSyncedStateJson(): String {
        val root = JSONObject()
        val favArray = JSONArray()
        viewModel.favoritesList.value.forEach { fav ->
            val obj = JSONObject()
            obj.put("id", fav.id)
            obj.put("subjectId", fav.id.removePrefix("moviebox_").removePrefix("anifam_").removePrefix("castle_").removePrefix("mxplayer_").removePrefix("tmdb_"))
            obj.put("name", fav.name)
            obj.put("poster", fav.poster)
            obj.put("isTvShow", fav.isTvShow)
            obj.put("rating", fav.rating ?: "")
            obj.put("year", fav.year ?: "")
            favArray.put(obj)
        }
        val histArray = JSONArray()
        viewModel.historyList.value.forEach { h ->
            val obj = JSONObject()
            obj.put("id", h.id)
            obj.put("subjectId", h.subjectId.removePrefix("moviebox_").removePrefix("anifam_").removePrefix("castle_").removePrefix("mxplayer_").removePrefix("tmdb_"))
            obj.put("name", h.name)
            obj.put("poster", h.poster)
            obj.put("isTvShow", h.isTvShow)
            obj.put("season", h.season)
            obj.put("episode", h.episode)
            obj.put("seeTime", h.seeTime)
            obj.put("totalTime", h.totalTime)
            histArray.put(obj)
        }
        root.put("watchlist", favArray)
        root.put("history", histArray)
        return root.toString()
    }

    @JavascriptInterface
    fun syncWatchlist(
        subjectId: String,
        provider: String,
        name: String,
        poster: String,
        isTvShow: Boolean,
        rating: String?,
        year: String?,
        add: Boolean
    ) {
        viewModel.syncWebWatchlistBridge(
            subjectId = subjectId,
            provider = provider,
            name = name,
            poster = poster,
            isTvShow = isTvShow,
            rating = rating?.takeIf { it.isNotBlank() },
            year = year?.takeIf { it.isNotBlank() },
            add = add
        )
    }

    @JavascriptInterface
    fun syncHistory(
        subjectId: String,
        provider: String,
        name: String,
        poster: String,
        isTvShow: Boolean,
        season: Int,
        episode: Int,
        seeTimeMs: Long,
        totalTimeMs: Long
    ) {
        viewModel.syncWebHistoryBridge(
            subjectId = subjectId,
            provider = provider,
            name = name,
            poster = poster,
            isTvShow = isTvShow,
            season = season,
            episode = episode,
            seeTimeMs = seeTimeMs,
            totalTimeMs = totalTimeMs
        )
    }

    @JavascriptInterface
    fun openExternalUrl(url: String) {
        onOpenExternal(url)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebPortalDialog(
    viewModel: MovieViewModel,
    initialUrl: String = "http://127.0.0.1:3000/web",
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isDark = isSystemInDarkTheme()
    val colorScheme = MaterialTheme.colorScheme
    var loadProgress by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var pageTitle by remember { mutableStateOf("DMXplay+ Web Player") }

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
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colorScheme.background)
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colorScheme.surface)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("web_portal_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Close Web Player",
                                tint = colorScheme.onSurface
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pageTitle,
                                color = colorScheme.onSurface,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.CloudDone,
                                    contentDescription = "Firebase Sync Connected",
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "DMXplay+ One UI • Cloud Bridge Active",
                                    color = colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { webViewRef?.reload() },
                            modifier = Modifier.testTag("web_portal_reload_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Reload",
                                tint = colorScheme.onSurface
                            )
                        }
                        IconButton(
                            onClick = {
                                try {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://dmxplay.site")).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    context.startActivity(intent)
                                } catch (_: Exception) {}
                            },
                            modifier = Modifier.testTag("web_portal_browser_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.OpenInBrowser,
                                contentDescription = "Open dmxplay.site in Browser",
                                tint = colorScheme.primary
                            )
                        }
                    }
                }

                if (loadProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { loadProgress / 100f },
                        color = colorScheme.primary,
                        trackColor = colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                    )
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.mediaPlaybackRequiresUserGesture = false
                                settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                settings.useWideViewPort = true
                                settings.loadWithOverviewMode = true
                                settings.allowFileAccess = true

                                val bridge = DmxPlayNativeBridge(viewModel, isDark) { externalUrl ->
                                    try {
                                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(externalUrl)).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        ctx.startActivity(intent)
                                    } catch (_: Exception) {}
                                }
                                addJavascriptInterface(bridge, "DmxPlayNativeBridge")
                                addJavascriptInterface(bridge, "AnyFilmNativeBridge")

                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        loadProgress = newProgress
                                    }

                                    override fun onReceivedTitle(view: WebView?, title: String?) {
                                        if (!title.isNullOrBlank()) {
                                            pageTitle = title
                                        }
                                    }
                                }

                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val url = request?.url?.toString() ?: return false
                                        if (url.endsWith(".apk", ignoreCase = true) ||
                                            url.contains("github.com/DonMcKendiez/AnyFilm/releases", ignoreCase = true) ||
                                            url.contains("t.me/", ignoreCase = true)
                                        ) {
                                            try {
                                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                }
                                                ctx.startActivity(intent)
                                            } catch (_: Exception) {}
                                            return true
                                        }
                                        return false
                                    }
                                }

                                loadUrl(initialUrl)
                                webViewRef = this
                            }
                        }
                    )
                }
            }
        }
    }
}
