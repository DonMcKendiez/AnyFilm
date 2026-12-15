package com.example.ui.screens.downloader

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.local.DownloadTaskEntity
import com.example.data.local.MovieDatabase
import com.example.player.AudioPlayerManager
import com.example.tools.DownloadExtractor
import com.example.tools.ExtractedMediaFormat
import com.example.tools.ExtractedMediaInfo
import com.example.tools.YtDlpEngine
import com.example.tools.YtDlpQueueManager
import com.example.tools.YtDlpTaskTelemetry
import com.example.tools.YtPlaylistInfo
import com.example.tools.YtSearchResult
import com.example.ui.components.DmxWaveformLoader
import com.example.ui.screens.DownloadScreen
import com.example.ui.viewmodel.MovieViewModel
import kotlinx.coroutines.launch
import java.io.File

private data class PlatformShortcut(
    val id: String,
    val label: String,
    val url: String,
    val icon: ImageVector,
    val tint: Color
)

@Composable
fun DownloaderHubScreen(
    viewModel: MovieViewModel,
    prefilledUrl: String? = null,
    onClearPrefilledUrl: () -> Unit = {},
    onOpenStatusSaver: () -> Unit,
    onOpenMp3Converter: () -> Unit,
    onOpenVault: () -> Unit,
    onOpenDeviceMedia: () -> Unit = {}
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val dao = remember(context) { MovieDatabase.getDatabase(context).movieDao() }
    val recentTasks by dao.getAllDownloadTasks().collectAsState(initial = emptyList())
    val telemetryMap by YtDlpQueueManager.telemetry.collectAsState()

    var showSavedQueueTab by remember { mutableStateOf(false) }
    var urlOrSearchInput by remember { mutableStateOf("") }
    var isWorking by remember { mutableStateOf(false) }
    var workingLabel by remember { mutableStateOf("Extracting formats...") }
    var extractError by remember { mutableStateOf<String?>(null) }

    var inspectedInfo by remember { mutableStateOf<ExtractedMediaInfo?>(null) }
    var inspectedPlaylist by remember { mutableStateOf<YtPlaylistInfo?>(null) }
    var searchResults by remember { mutableStateOf<List<YtSearchResult>>(emptyList()) }
    var searchFilter by remember { mutableStateOf("ALL") } // ALL | SHORTS | FULL
    var useAria2c by remember { mutableStateOf(false) }
    var showEngineInfoDialog by remember { mutableStateOf(false) }

    var browserTargetUrl by remember { mutableStateOf<String?>(null) }
    var browserTitle by remember { mutableStateOf("YouTube Browser") }

    // Warm up yt-dlp + FFmpeg + aria2c binaries quietly when entering the hub
    LaunchedEffect(Unit) {
        YtDlpEngine.ensureInitialized(context)
    }

    fun inspectUrlOrPlaylist(targetUrl: String) {
        val cleaned = targetUrl.trim()
        if (cleaned.isBlank()) return
        urlOrSearchInput = cleaned
        extractError = null
        focusManager.clearFocus()
        isWorking = true
        val isPlaylist = YtDlpEngine.isPlaylistUrl(cleaned)
        workingLabel = if (isPlaylist) "Loading playlist entries..." else "Extracting formats with yt-dlp..."
        scope.launch {
            if (isPlaylist) {
                val plRes = YtDlpEngine.inspectPlaylist(context, cleaned)
                isWorking = false
                plRes.onSuccess { pl ->
                    inspectedPlaylist = pl
                }.onFailure { err ->
                    // Fallback to single video extraction if playlist URL was actually a single watch link
                    isWorking = true
                    workingLabel = "Probing video formats..."
                    val singleRes = DownloadExtractor.inspectUrl(context, cleaned)
                    isWorking = false
                    singleRes.onSuccess { info -> inspectedInfo = info }
                        .onFailure {
                            extractError = err.message ?: "Unable to load playlist or video."
                        }
                }
            } else {
                val res = DownloadExtractor.inspectUrl(context, cleaned)
                isWorking = false
                res.onSuccess { info ->
                    inspectedInfo = info
                }.onFailure { err ->
                    extractError = err.message ?: "Unable to extract stream formats from URL."
                }
            }
        }
    }

    fun runSearch(query: String) {
        val cleaned = query.trim()
        if (cleaned.isBlank()) return
        extractError = null
        focusManager.clearFocus()
        isWorking = true
        workingLabel = "Searching YouTube via yt-dlp..."
        scope.launch {
            val res = YtDlpEngine.searchYouTube(context, cleaned, limit = 15)
            isWorking = false
            res.onSuccess { list ->
                searchResults = list
                if (list.isEmpty()) {
                    extractError = "No YouTube results found for \"$cleaned\"."
                }
            }.onFailure { err ->
                extractError = err.message ?: "YouTube search failed. Check connection or try pasting a URL."
            }
        }
    }

    fun submitInput() {
        val trimmed = urlOrSearchInput.trim()
        if (trimmed.isBlank()) return
        if (YtDlpEngine.isHttpUrl(trimmed)) {
            inspectUrlOrPlaylist(trimmed)
        } else {
            runSearch(trimmed)
        }
    }

    fun quickQueueSearchResult(item: YtSearchResult, asMp3: Boolean) {
        scope.launch {
            val fmt = if (asMp3) {
                ExtractedMediaFormat(
                    id = "quick_mp3_320",
                    label = "MP3 High Quality (320kbps)",
                    quality = "320kbps MP3",
                    mimeType = "audio/mpeg",
                    isAudioOnly = true,
                    downloadUrl = item.url,
                    extension = "mp3",
                    ytDlpFormatSelector = "bestaudio/best",
                    audioFormat = "mp3",
                    audioBitrate = "320K"
                )
            } else {
                ExtractedMediaFormat(
                    id = "quick_vid_1080",
                    label = "1080p Full HD (MP4)",
                    quality = "1080p",
                    mimeType = "video/mp4",
                    isAudioOnly = false,
                    downloadUrl = item.url,
                    extension = "mp4",
                    ytDlpFormatSelector = "bestvideo[height<=1080][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=1080]+bestaudio/best[height<=1080]/best"
                )
            }
            DownloadExtractor.enqueueDownload(
                context = context,
                title = item.title,
                format = fmt,
                sourceUrl = item.url,
                thumbnailUrl = item.thumbnailUrl,
                platform = if (asMp3) "MUSIC" else "YOUTUBE",
                useAria2c = useAria2c
            )
            Toast.makeText(
                context,
                if (asMp3) "Queued MP3: ${item.title}" else "Queued 1080p MP4: ${item.title}",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun playCompletedTask(task: DownloadTaskEntity) {
        val path = task.localFilePath
        if (path.isBlank()) {
            Toast.makeText(context, "File path unavailable yet.", Toast.LENGTH_SHORT).show()
            return
        }
        val isAudio = task.sourcePlatform.equals("MUSIC", true) ||
            path.endsWith(".mp3", true) ||
            path.endsWith(".m4a", true) ||
            path.endsWith(".aac", true) ||
            path.endsWith(".opus", true)

        if (isAudio) {
            val uri = if (path.startsWith("content://", true) || path.startsWith("file://", true)) {
                Uri.parse(path)
            } else {
                Uri.fromFile(File(path))
            }
            AudioPlayerManager.playSingleUri(context, uri, task.title)
            AudioPlayerManager.isFullNowPlayingVisible = true
        } else {
            if (path.startsWith("content://", true)) {
                viewModel.playingDownloadedUri = path to task.title
            } else {
                val file = File(path)
                if (file.exists()) {
                    viewModel.playingDownloadedFile = file
                } else {
                    viewModel.playingDownloadedUri = path to task.title
                }
            }
        }
    }

    LaunchedEffect(prefilledUrl) {
        if (!prefilledUrl.isNullOrBlank()) {
            showSavedQueueTab = false
            inspectUrlOrPlaylist(prefilledUrl)
            onClearPrefilledUrl()
        }
    }

    if (browserTargetUrl != null) {
        YouTubeWebBrowserDialog(
            initialUrl = browserTargetUrl!!,
            platformTitle = browserTitle,
            onDownloadDetectedUrl = { pageUrl ->
                browserTargetUrl = null
                inspectUrlOrPlaylist(pageUrl)
            },
            onDismiss = { browserTargetUrl = null }
        )
    }

    if (showEngineInfoDialog) {
        UpstreamForkInfoDialog(onDismiss = { showEngineInfoDialog = false })
    }

    if (inspectedInfo != null) {
        val info = inspectedInfo!!
        FormatPickerDialog(
            info = info,
            useAria2c = useAria2c,
            onToggleAria2c = { useAria2c = it },
            onSelectFormat = { fmt ->
                scope.launch {
                    DownloadExtractor.enqueueDownload(
                        context = context,
                        title = info.title,
                        format = fmt,
                        sourceUrl = info.sourceUrl,
                        thumbnailUrl = info.thumbnailUrl,
                        platform = if (fmt.isAudioOnly) "MUSIC" else info.platform,
                        useAria2c = useAria2c
                    )
                    Toast.makeText(context, "Added to queue: ${fmt.label}", Toast.LENGTH_SHORT).show()
                    inspectedInfo = null
                }
            },
            onDismiss = { inspectedInfo = null }
        )
    }

    if (inspectedPlaylist != null) {
        val pl = inspectedPlaylist!!
        PlaylistBatchDialog(
            playlist = pl,
            useAria2c = useAria2c,
            onToggleAria2c = { useAria2c = it },
            onEnqueueBatch = { indices, asAudio, qualityHeight ->
                val selectedEntries = indices.mapNotNull { pl.entries.getOrNull(it) }
                if (selectedEntries.isNotEmpty()) {
                    val fmt = if (asAudio) {
                        ExtractedMediaFormat(
                            id = "batch_mp3_320",
                            label = "MP3 High Quality (320kbps)",
                            quality = "320kbps MP3",
                            mimeType = "audio/mpeg",
                            isAudioOnly = true,
                            downloadUrl = "",
                            extension = "mp3",
                            ytDlpFormatSelector = "bestaudio/best",
                            audioFormat = "mp3",
                            audioBitrate = "320K"
                        )
                    } else {
                        ExtractedMediaFormat(
                            id = "batch_vid_$qualityHeight",
                            label = "${qualityHeight}p Full HD (MP4)",
                            quality = "${qualityHeight}p",
                            mimeType = "video/mp4",
                            isAudioOnly = false,
                            downloadUrl = "",
                            extension = "mp4",
                            ytDlpFormatSelector = "bestvideo[height<=$qualityHeight][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=$qualityHeight]+bestaudio/best[height<=$qualityHeight]/best"
                        )
                    }
                    scope.launch {
                        val count = YtDlpQueueManager.enqueueBatch(
                            context = context,
                            entries = selectedEntries,
                            format = fmt,
                            playlistTitle = pl.title,
                            useAria2c = useAria2c
                        )
                        Toast.makeText(context, "Queued $count items from ${pl.title}", Toast.LENGTH_SHORT).show()
                        inspectedPlaylist = null
                    }
                }
            },
            onDismiss = { inspectedPlaylist = null }
        )
    }

    val platforms = remember {
        listOf(
            PlatformShortcut("yt", "YouTube", "https://m.youtube.com", Icons.Filled.PlayCircle, Color(0xFFFF2B38)),
            PlatformShortcut("shorts", "Shorts", "https://m.youtube.com/shorts", Icons.Filled.Bolt, Color(0xFFFF5722)),
            PlatformShortcut("music", "YT Music", "https://music.youtube.com", Icons.Filled.MusicNote, Color(0xFF0381FE)),
            PlatformShortcut("ig", "Instagram", "https://www.instagram.com", Icons.Filled.CameraAlt, Color(0xFFD62976)),
            PlatformShortcut("fb", "Facebook", "https://m.facebook.com", Icons.Filled.Public, Color(0xFF1877F2)),
            PlatformShortcut("tt", "TikTok", "https://www.tiktok.com", Icons.Filled.Videocam, Color(0xFF28B8E8))
        )
    }

    val filteredSearchResults = remember(searchResults, searchFilter) {
        when (searchFilter) {
            "SHORTS" -> searchResults.filter { it.isShort }
            "FULL" -> searchResults.filter { !it.isShort }
            else -> searchResults
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // Header with Engine Pill + Mode Switcher Pills (Hub | Saved)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "Downloads",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Surface(
                    onClick = { showEngineInfoDialog = true },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Filled.Verified,
                            contentDescription = "Engine Info",
                            tint = Color(0xFF28B8E8),
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "yt-dlp + FFmpeg",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF28B8E8)
                        )
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = CircleShape,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            ) {
                Row(modifier = Modifier.padding(4.dp)) {
                    Surface(
                        onClick = { showSavedQueueTab = false },
                        shape = CircleShape,
                        color = if (!showSavedQueueTab) MaterialTheme.colorScheme.primary else Color.Transparent
                    ) {
                        Text(
                            text = "Hub",
                            color = if (!showSavedQueueTab) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                    Surface(
                        onClick = { showSavedQueueTab = true },
                        shape = CircleShape,
                        color = if (showSavedQueueTab) MaterialTheme.colorScheme.primary else Color.Transparent
                    ) {
                        Text(
                            text = "Saved",
                            color = if (showSavedQueueTab) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        if (showSavedQueueTab) {
            Box(modifier = Modifier.weight(1f)) {
                DownloadScreen(viewModel)
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Featured Button to open Device Media (All Videos & Audio stored on device)
                item {
                    ToolRowCard(
                        icon = Icons.Filled.PermMedia,
                        tint = Color(0xFF28B8E8),
                        title = "Device Media (Videos & Audio)",
                        subtitle = "Browse all videos & songs on your device or pick any file",
                        testTag = "open_device_media_button",
                        onClick = onOpenDeviceMedia
                    )
                }

                // Unified Snaptube Search & Multi-Site URL Extractor Card
                item {
                    Card(
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Search YouTube or Paste Any Media Link",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            OutlinedTextField(
                                value = urlOrSearchInput,
                                onValueChange = { urlOrSearchInput = it },
                                placeholder = { Text("Search songs/videos or paste YouTube / IG / TikTok link") },
                                singleLine = true,
                                shape = CircleShape,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { submitInput() }),
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (YtDlpEngine.isHttpUrl(urlOrSearchInput)) Icons.Filled.Link else Icons.Filled.Search,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                trailingIcon = {
                                    Row {
                                        if (urlOrSearchInput.isNotBlank()) {
                                            IconButton(onClick = {
                                                urlOrSearchInput = ""
                                                extractError = null
                                            }) {
                                                Icon(Icons.Filled.Clear, contentDescription = "Clear")
                                            }
                                        }
                                        IconButton(onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                                            if (!clip.isNullOrBlank()) {
                                                urlOrSearchInput = clip
                                                if (YtDlpEngine.isHttpUrl(clip)) {
                                                    inspectUrlOrPlaylist(clip)
                                                }
                                            } else {
                                                Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                            }
                                        }) {
                                            Icon(Icons.Filled.ContentPaste, contentDescription = "Paste Link")
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("downloader_url_input")
                            )

                            val looksLikeUrl = YtDlpEngine.isHttpUrl(urlOrSearchInput)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = { submitInput() },
                                    enabled = !isWorking && urlOrSearchInput.isNotBlank(),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("downloader_extract_button")
                                ) {
                                    Icon(
                                        imageVector = if (looksLikeUrl) Icons.Filled.Download else Icons.Filled.Search,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (looksLikeUrl) "Get Formats" else "Search YT",
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        browserTitle = "YouTube & Platforms"
                                        browserTargetUrl = "https://m.youtube.com"
                                    },
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("open_youtube_browser_button")
                                ) {
                                    Icon(Icons.Filled.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("YT Browser", fontWeight = FontWeight.Bold)
                                }
                            }

                            if (isWorking) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    DmxWaveformLoader(caption = workingLabel, ringSize = 68.dp)
                                }
                            }
                            if (!extractError.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(
                                            text = extractError!!,
                                            color = MaterialTheme.colorScheme.error,
                                            fontSize = 12.sp
                                        )
                                        if (looksLikeUrl) {
                                            TextButton(
                                                onClick = {
                                                    browserTitle = "Sign In & Extract"
                                                    browserTargetUrl = urlOrSearchInput.trim()
                                                }
                                            ) {
                                                Text("Open in Built-In Browser", fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // In-App YouTube Search Results (with Shorts Filter + 1-Tap MP3 / 1080p / Formats)
                if (searchResults.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "YOUTUBE RESULTS (${filteredSearchResults.size})",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                letterSpacing = 1.sp
                            )
                            TextButton(onClick = { searchResults = emptyList() }) {
                                Text("Clear", fontSize = 12.sp)
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf("ALL" to "All", "FULL" to "Full Videos", "SHORTS" to "Shorts")) { (key, label) ->
                                FilterChip(
                                    selected = searchFilter == key,
                                    onClick = { searchFilter = key },
                                    label = { Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold) },
                                    shape = CircleShape
                                )
                            }
                        }
                    }
                    items(filteredSearchResults, key = { it.id }) { item ->
                        SearchResultCard(
                            item = item,
                            onQuickMp3 = { quickQueueSearchResult(item, asMp3 = true) },
                            onQuickHd = { quickQueueSearchResult(item, asMp3 = false) },
                            onAllFormats = { inspectUrlOrPlaylist(item.url) }
                        )
                    }
                }

                // Social & Web Sites Launcher Row
                item {
                    Text(
                        text = "PLATFORMS & BROWSER",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(platforms, key = { it.id }) { plat ->
                            Card(
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier
                                    .width(96.dp)
                                    .clickable {
                                        browserTitle = plat.label
                                        browserTargetUrl = plat.url
                                    }
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(plat.icon, contentDescription = plat.label, tint = plat.tint, modifier = Modifier.size(28.dp))
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(plat.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }
                            }
                        }
                    }
                }

                // Active & Recent yt-dlp / FFmpeg Queue
                if (recentTasks.isNotEmpty()) {
                    item {
                        Text(
                            text = "DOWNLOAD QUEUE (${recentTasks.size})",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            letterSpacing = 1.sp
                        )
                    }
                    items(recentTasks.take(16), key = { it.id }) { task ->
                        val telemetry = telemetryMap[task.id]
                        ActiveQueueTaskCard(
                            task = task,
                            telemetry = telemetry,
                            onCancel = { YtDlpQueueManager.cancelTask(context, task.id) },
                            onRetry = { YtDlpQueueManager.retryTask(context, task) },
                            onPlay = { playCompletedTask(task) },
                            onDelete = { scope.launch { dao.deleteDownloadTask(task.id) } }
                        )
                    }
                }

                // Utility Tools Row (WhatsApp Status Saver, MP3 Converter, Private Vault)
                item {
                    Text(
                        text = "UTILITY TOOLS",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ToolRowCard(
                            icon = Icons.Filled.Message,
                            tint = Color(0xFF25D366),
                            title = "WhatsApp Status Saver",
                            subtitle = "Save viewed image & video statuses offline",
                            testTag = "tool_status_saver",
                            onClick = onOpenStatusSaver
                        )
                        ToolRowCard(
                            icon = Icons.Filled.AudioFile,
                            tint = MaterialTheme.colorScheme.primary,
                            title = "Video to MP3 / M4A Converter",
                            subtitle = "Extract clean audio tracks from local videos",
                            testTag = "tool_mp3_converter",
                            onClick = onOpenMp3Converter
                        )
                        ToolRowCard(
                            icon = Icons.Filled.Lock,
                            tint = Color(0xFFB92BFF),
                            title = "Private Media Vault",
                            subtitle = "PIN & Biometric locked hidden folder (.nomedia)",
                            testTag = "tool_private_vault",
                            onClick = onOpenVault
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultCard(
    item: YtSearchResult,
    onQuickMp3: () -> Unit,
    onQuickHd: () -> Unit,
    onAllFormats: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    AsyncImage(
                        model = item.thumbnailUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 112.dp, height = 66.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black)
                    )
                    val dur = YtDlpEngine.formatDuration(item.durationSec)
                    if (dur.isNotBlank()) {
                        Surface(
                            color = Color.Black.copy(alpha = 0.78f),
                            shape = CircleShape,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(4.dp)
                        ) {
                            Text(
                                text = dur,
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = item.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (item.isShort) {
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFFFF5722).copy(alpha = 0.2f)
                            ) {
                                Text(
                                    text = "SHORTS",
                                    color = Color(0xFFFF7043),
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = item.author,
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onQuickMp3,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.weight(1f).height(36.dp)
                ) {
                    Icon(Icons.Filled.MusicNote, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("MP3", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onQuickHd,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.weight(1f).height(36.dp)
                ) {
                    Icon(Icons.Filled.Hd, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("1080p", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                FilledTonalButton(
                    onClick = onAllFormats,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.weight(1f).height(36.dp)
                ) {
                    Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Formats", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ActiveQueueTaskCard(
    task: DownloadTaskEntity,
    telemetry: YtDlpTaskTelemetry?,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onPlay: () -> Unit,
    onDelete: () -> Unit
) {
    val isActive = task.status == "QUEUED" || task.status == "DOWNLOADING"
    val isCompleted = task.status == "COMPLETED"
    val isFailedOrCancelled = task.status == "FAILED" || task.status == "CANCELLED"
    val pct = telemetry?.progressPct ?: task.progress

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (task.thumbnailUrl.isNotBlank()) {
                    AsyncImage(
                        model = task.thumbnailUrl,
                        contentDescription = task.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 64.dp, height = 42.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                } else {
                    Icon(
                        imageVector = if (isCompleted) Icons.Filled.DownloadDone else Icons.Filled.Downloading,
                        contentDescription = null,
                        tint = if (isCompleted) Color(0xFF1DB954) else MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val stageText = when {
                        isActive -> {
                            val stage = telemetry?.stage ?: task.status
                            val eta = telemetry?.etaSeconds?.takeIf { it > 0L }?.let { " • ETA ${it}s" }.orEmpty()
                            "${task.formatLabel} • $stage $pct%$eta"
                        }
                        isCompleted -> {
                            val sz = YtDlpEngine.formatBytesHuman(task.bytesTotal)
                            if (sz.isNotBlank()) "${task.formatLabel} • $sz • Ready" else "${task.formatLabel} • Ready"
                        }
                        else -> "${task.formatLabel} • ${telemetry?.statusLine ?: task.status}"
                    }
                    Text(
                        text = stageText,
                        fontSize = 11.5.sp,
                        color = if (task.status == "FAILED") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                when {
                    isActive -> {
                        IconButton(onClick = onCancel) {
                            Icon(Icons.Filled.StopCircle, contentDescription = "Cancel Download", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    isCompleted -> {
                        FilledTonalIconButton(onClick = onPlay) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Play Offline")
                        }
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Filled.Close, contentDescription = "Remove Task")
                        }
                    }
                    isFailedOrCancelled -> {
                        IconButton(onClick = onRetry) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Retry Download", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Filled.Close, contentDescription = "Remove Task")
                        }
                    }
                    else -> {
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Filled.Close, contentDescription = "Remove Task")
                        }
                    }
                }
            }

            if (isActive) {
                LinearProgressIndicator(
                    progress = { (pct / 100f).coerceIn(0f, 1f) },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape)
                )
            }
        }
    }
}

@Composable
private fun ToolRowCard(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = title, tint = tint, modifier = Modifier.size(26.dp))
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Filled.ChevronRight, contentDescription = "Open", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
