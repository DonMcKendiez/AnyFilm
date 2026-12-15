package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.LayoutInflater
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.example.R
import com.example.data.model.Episode
import com.example.data.model.MovieSubject
import com.example.data.model.SubtitleItem
import com.example.data.network.CastleNetworkClient
import com.example.player.AudioPlayerManager
import com.example.tools.CachedSubtitleTrack
import com.example.tools.SubtitleCacheManager
import com.example.ui.components.DmxWaveformLoader
import com.example.ui.screens.player.EqualizerDialog
import com.example.ui.screens.player.VishaLoopMode
import com.example.ui.screens.player.VishaPlayerHud
import com.example.ui.screens.player.VishaRightDrawer
import com.example.ui.screens.player.VishaSubtitleOption
import com.example.ui.screens.player.VishaSubtitleSideDrawer
import com.example.ui.screens.player.VishaThumbItem
import com.example.ui.screens.player.VishaToolsSideDrawer
import com.example.ui.screens.player.formatVishaHms
import com.example.ui.theme.*
import com.example.ui.viewmodel.MovieViewModel
import com.example.util.ImageOptimizer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class DetailCommentItem(
    val id: String,
    val author: String,
    val timeAgo: String,
    val body: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(viewModel: MovieViewModel) {
    val subject = viewModel.selectedSubject ?: return
    val context = LocalContext.current
    val activity = remember(context) { context as? Activity }
    val detailScope = rememberCoroutineScope()

    val isFav by viewModel.isFavoriteFlow(subject.id).collectAsState(false)
    val isReminded by viewModel.isReminderSetFlow("subj_${subject.id}").collectAsState(false)
    val trendingFallback by viewModel.trendingMovies.collectAsState()

    var showInfoExpanded by remember(subject.id) { mutableStateOf(false) }
    var showAllEpisodesSheet by remember(subject.id) { mutableStateOf(false) }
    var activeBottomTab by remember(subject.id) { mutableStateOf("FOR_YOU") } // FOR_YOU | COMMENTS

    var resourceMenuExpanded by remember { mutableStateOf(false) }
    var seasonMenuExpanded by remember { mutableStateOf(false) }

    val commentsMap = remember { mutableStateMapOf<String, List<DetailCommentItem>>() }
    var commentDraft by remember(subject.id) { mutableStateOf("") }
    val activeComments = commentsMap[subject.id] ?: remember(subject.id) {
        listOf(
            DetailCommentItem("c1", "CinemaFan", "2h ago", "Great pacing and crisp 1080p stream!"),
            DetailCommentItem("c2", "StreamWatcher", "5h ago", "Auto-subtitles synced cleanly right from the start.")
        )
    }

    // Inline Player Overlay / Drawer State
    var isInlineControllerVisible by remember { mutableStateOf(true) }
    var inlineHudInteractionToken by remember { mutableStateOf(0L) }
    var isInlinePlaying by remember { mutableStateOf(true) }
    var isInlineBuffering by remember { mutableStateOf(false) }
    var isInlineMuted by remember { mutableStateOf(false) }
    var isInlineAudioOnly by remember { mutableStateOf(false) }
    var inlineSpeed by remember { mutableStateOf(1.0f) }
    var inlineResizeMode by remember { mutableStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var inlineProgressMs by remember { mutableStateOf(0L) }
    var inlineDurationMs by remember { mutableStateOf(0L) }
    var isInlineSeeking by remember { mutableStateOf(false) }
    var inlineSeekPosMs by remember { mutableStateOf(0L) }
    var lastInlineSeekTime by remember { mutableStateOf(0L) }
    var inlinePlayerViewRef by remember { mutableStateOf<PlayerView?>(null) }

    var activeRightDrawer by remember { mutableStateOf(VishaRightDrawer.NONE) }
    var showEqualizerDialog by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var showGestureDialog by remember { mutableStateOf(false) }
    var sleepTimerMinutes by remember { mutableStateOf(0) }
    var sleepRemainingMs by remember { mutableStateOf(0L) }
    var loopMode by remember { mutableStateOf(VishaLoopMode.REPEAT_ALL) }

    var inlineDoubleTapSide by remember { mutableStateOf<String?>(null) }
    var inlineDoubleTapText by remember { mutableStateOf<String?>(null) }
    var inlineGestureAnimTrigger by remember { mutableStateOf(0L) }

    val isInlineActive = viewModel.isInlineDetailPlayback && viewModel.playInfo != null
    val playInfo = viewModel.playInfo
    val rawStreamUrl = viewModel.selectedStream?.url.orEmpty()
    val streamUrl = if (rawStreamUrl == "https://macdn.aoneroom.com/other/2026/09/04/b164fbfb4347792950bdfbfb563d39d9.mp4") "" else rawStreamUrl
    val selectedCookie = viewModel.selectedStream?.cookie.orEmpty()

    val inlineSubSessionId = remember(subject.id, viewModel.currentEpisode?.episodeId, isInlineActive) {
        "inline_${subject.id}_${viewModel.currentEpisode?.episodeId ?: "movie"}_${System.currentTimeMillis()}"
    }
    var cachedInlineSubTracks by remember(inlineSubSessionId) {
        mutableStateOf<List<CachedSubtitleTrack>>(emptyList())
    }
    var selectedCachedSubPath by remember(inlineSubSessionId) { mutableStateOf<String?>(null) }
    var isDownloadingSub by remember { mutableStateOf(false) }
    var subStatusMsg by remember { mutableStateOf<String?>(null) }
    var inlineSubReloadToken by remember { mutableStateOf(0) }
    var pendingSeekRestoreMs by remember { mutableStateOf<Long?>(null) }

    BackHandler {
        when {
            activeRightDrawer != VishaRightDrawer.NONE -> {
                activeRightDrawer = VishaRightDrawer.NONE
                isInlineControllerVisible = false
            }
            showAllEpisodesSheet -> showAllEpisodesSheet = false
            isInlineActive -> {
                SubtitleCacheManager.clearSessionSubtitles(context, inlineSubSessionId)
                viewModel.stopInlinePlayback()
            }
            else -> {
                viewModel.stopInlinePlayback()
                viewModel.selectedSubject = null
            }
        }
    }

    LaunchedEffect(inlineGestureAnimTrigger) {
        if (inlineGestureAnimTrigger > 0L) {
            delay(750L)
            inlineDoubleTapSide = null
            inlineDoubleTapText = null
        }
    }

    // 2-second inactivity auto-hide only while playing
    LaunchedEffect(
        isInlineActive,
        isInlineControllerVisible,
        isInlinePlaying,
        isInlineSeeking,
        activeRightDrawer,
        inlineHudInteractionToken
    ) {
        if (isInlineActive && isInlineControllerVisible && isInlinePlaying && !isInlineSeeking && activeRightDrawer == VishaRightDrawer.NONE) {
            delay(2000L)
            isInlineControllerVisible = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
    ) {
        // 1. TOP-PINNED 16:9 MEDIA VIEWPORT (Idle Backdrop OR Live Inline Visha Player)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black)
                .statusBarsPadding()
                .aspectRatio(16f / 9f)
        ) {
            if (!isInlineActive) {
                val optimalBackdropUrl = remember(subject.backdrop, subject.poster) {
                    val sourceUrl = subject.backdrop?.ifBlank { null } ?: subject.poster
                    ImageOptimizer.getOptimalUrl(sourceUrl, 1080)
                }
                val ambientColor = remember(subject.averageHue) {
                    ImageOptimizer.parseAverageHue(subject.averageHue)
                }
                val placeholderPainter = remember(subject.blurHash, ambientColor) {
                    ImageOptimizer.getBlurHashPainter(subject.blurHash, 30, 20)
                        ?: ColorPainter(ambientColor)
                }

                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(optimalBackdropUrl)
                        .memoryCacheKey(optimalBackdropUrl)
                        .diskCacheKey(optimalBackdropUrl)
                        .precision(Precision.EXACT)
                        .crossfade(true)
                        .build(),
                    contentDescription = subject.name,
                    contentScale = ContentScale.Crop,
                    placeholder = placeholderPainter,
                    error = placeholderPainter,
                    modifier = Modifier.fillMaxSize()
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.50f),
                                    Color.Black.copy(alpha = 0.22f),
                                    Color.Black.copy(alpha = 0.72f)
                                )
                            )
                        )
                )

                // Top Back & Remind controls
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            viewModel.stopInlinePlayback()
                            viewModel.selectedSubject = null
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.56f))
                            .testTag("detail_close_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }

                    IconButton(
                        onClick = { viewModel.toggleSubjectReminder(context, subject) },
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(if (isReminded) OneUiBlue.copy(alpha = 0.85f) else Color.Black.copy(alpha = 0.56f))
                            .testTag("detail_remind_button")
                    ) {
                        Icon(
                            imageVector = if (isReminded) Icons.Filled.NotificationsActive else Icons.Outlined.Notifications,
                            contentDescription = if (subject.isTvShow) "Track new episodes" else "Remind me",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Center Play Now Circle
                Box(
                    modifier = Modifier.align(Alignment.Center),
                    contentAlignment = Alignment.Center
                ) {
                    if (viewModel.isPlaybackLoading) {
                        CircularProgressIndicator(color = OneUiBlue, modifier = Modifier.size(46.dp))
                    } else {
                        Surface(
                            onClick = {
                                if ((viewModel.isCastle || viewModel.isAniFam) && !viewModel.refreshPremiumUnlockStatus()) {
                                    viewModel.showSupportDialog = true
                                } else if (!subject.isTvShow) {
                                    viewModel.selectMovieDirect(inline = true)
                                } else {
                                    val targetEp = viewModel.currentEpisode ?: viewModel.episodesList.firstOrNull()
                                    if (targetEp != null) {
                                        viewModel.selectEpisode(targetEp, inline = true)
                                    } else {
                                        Toast.makeText(context, "Loading episodes...", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.65f),
                            border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.88f)),
                            modifier = Modifier
                                .size(60.dp)
                                .testTag("hero_play_movie_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = "Play Inline",
                                    tint = Color.White,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                        }
                    }
                }

                if (subject.isTvShow && viewModel.episodesList.isNotEmpty()) {
                    val activeEp = viewModel.currentEpisode ?: viewModel.episodesList.first()
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black.copy(alpha = 0.68f),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                    ) {
                        Text(
                            text = "S${activeEp.seasonNumber} • E${activeEp.episodeNumber.toString().padStart(2, '0')} ${activeEp.title}",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            } else {
                // LIVE INLINE 16:9 EXOPLAYER WITH VISHA HUD + EPHEMERAL SUBTITLES
                val inlineExoPlayer = remember {
                    val audioAttributes = androidx.media3.common.AudioAttributes.Builder()
                        .setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .build()
                    ExoPlayer.Builder(context)
                        .setAudioAttributes(audioAttributes, true)
                        .build()
                }

                // Auto-download & cache English + device-language subtitles for inline stream
                LaunchedEffect(inlineSubSessionId, streamUrl) {
                    if (streamUrl.isNotBlank()) {
                        val tracks = SubtitleCacheManager.resolveAndCacheStreamingSubtitles(
                            context = context,
                            sessionId = inlineSubSessionId,
                            title = subject.name,
                            isTvShow = subject.isTvShow,
                            season = viewModel.currentEpisode?.seasonNumber,
                            episode = viewModel.currentEpisode?.episodeNumber,
                            providerSubs = playInfo?.subTitleList ?: emptyList()
                        )
                        cachedInlineSubTracks = tracks
                        val preferred = tracks.firstOrNull { it.languageCode == "en" } ?: tracks.firstOrNull()
                        if (preferred != null && selectedCachedSubPath == null) {
                            selectedCachedSubPath = preferred.file.absolutePath
                        }
                        if (tracks.isNotEmpty()) {
                            val cur = inlineExoPlayer.currentPosition
                            if (cur > 0L) pendingSeekRestoreMs = cur
                            inlineSubReloadToken++
                        }
                    }
                }

                // Immediate cleanup of ephemeral cached subtitles on dispose OR playback completion
                DisposableEffect(inlineExoPlayer, inlineSubSessionId) {
                    val listener = object : Player.Listener {
                        override fun onPlaybackStateChanged(state: Int) {
                            isInlineBuffering = (state == Player.STATE_BUFFERING)
                            if (state == Player.STATE_READY) {
                                val dur = inlineExoPlayer.duration
                                if (dur > 0L) inlineDurationMs = dur
                            } else if (state == Player.STATE_ENDED) {
                                SubtitleCacheManager.clearSessionSubtitles(context, inlineSubSessionId)
                            }
                        }
                        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                            isInlinePlaying = playWhenReady
                        }
                    }
                    inlineExoPlayer.addListener(listener)
                    onDispose {
                        val pos = runCatching { inlineExoPlayer.currentPosition }.getOrDefault(0L)
                        if (pos > 0L) viewModel.playbackProgressMs = pos
                        SubtitleCacheManager.clearSessionSubtitles(context, inlineSubSessionId)
                        inlineExoPlayer.removeListener(listener)
                        inlineExoPlayer.release()
                    }
                }

                LaunchedEffect(isInlinePlaying) {
                    if (isInlinePlaying) {
                        while (true) {
                            if (!isInlineSeeking && System.currentTimeMillis() - lastInlineSeekTime > 1200L) {
                                val pos = inlineExoPlayer.currentPosition
                                val dur = inlineExoPlayer.duration
                                if (dur > 0L) {
                                    inlineProgressMs = pos
                                    inlineDurationMs = dur
                                    viewModel.playbackProgressMs = pos
                                }
                            }
                            delay(800L)
                        }
                    }
                }

                // Sleep timer countdown
                LaunchedEffect(sleepTimerMinutes) {
                    if (sleepTimerMinutes <= 0) {
                        sleepRemainingMs = 0L
                    } else {
                        sleepRemainingMs = sleepTimerMinutes * 60_000L
                        while (sleepRemainingMs > 0L) {
                            delay(1000L)
                            sleepRemainingMs = (sleepRemainingMs - 1000L).coerceAtLeast(0L)
                        }
                        inlineExoPlayer.pause()
                        isInlinePlaying = false
                        sleepTimerMinutes = 0
                        Toast.makeText(context, "Sleep timer ended • Playback paused", Toast.LENGTH_SHORT).show()
                    }
                }

                LaunchedEffect(loopMode) {
                    inlineExoPlayer.repeatMode = when (loopMode) {
                        VishaLoopMode.REPEAT_ALL -> Player.REPEAT_MODE_ALL
                        VishaLoopMode.REPEAT_ONE -> Player.REPEAT_MODE_ONE
                        else -> Player.REPEAT_MODE_OFF
                    }
                    inlineExoPlayer.shuffleModeEnabled = (loopMode == VishaLoopMode.SHUFFLE)
                }

                LaunchedEffect(isInlineMuted) {
                    inlineExoPlayer.volume = if (isInlineMuted) 0f else 1f
                }

                LaunchedEffect(streamUrl, viewModel.currentEpisode?.episodeId, inlineSubReloadToken) {
                    if (streamUrl.isNotBlank()) {
                        val defaultUa = when {
                            viewModel.isCastle || streamUrl.contains("fcxmb.com") -> "okhttp/4.9.0"
                            viewModel.isAniFam -> "okhttp/4.12.0"
                            else -> "MovieBoxPro/16.2.1 (Android 14; com.community.mbox.in)"
                        }
                        val httpDataSourceFactory = androidx.media3.datasource.DefaultHttpDataSource.Factory()
                            .setUserAgent(defaultUa)
                            .setConnectTimeoutMs(15000)
                            .setReadTimeoutMs(20000)
                            .setAllowCrossProtocolRedirects(true)

                        val requestHeaders = mutableMapOf<String, String>()
                        if (viewModel.isAniFam || streamUrl.contains("dramahot.top") || streamUrl.contains("zokoanime")) {
                            requestHeaders["Referer"] = "https://zokoanime.video/"
                            requestHeaders["Origin"] = "https://zokoanime.video"
                        }
                        if (selectedCookie.isNotEmpty()) {
                            if (selectedCookie.contains("=") && (selectedCookie.contains("Referer=") || selectedCookie.contains("Origin="))) {
                                selectedCookie.split(";").forEach { pair ->
                                    val parts = pair.split("=", limit = 2)
                                    if (parts.size == 2) requestHeaders[parts[0].trim()] = parts[1].trim()
                                }
                            } else {
                                requestHeaders["Cookie"] = selectedCookie
                            }
                        }
                        if (requestHeaders.isNotEmpty()) {
                            httpDataSourceFactory.setDefaultRequestProperties(requestHeaders)
                        }

                        val cacheDataSourceFactory = androidx.media3.datasource.cache.CacheDataSource.Factory()
                            .setCache(VideoCacheManager.getCache(context))
                            .setUpstreamDataSourceFactory(httpDataSourceFactory)
                            .setCacheKeyFactory { VideoCacheManager.getCacheKey(it.uri) }
                            .setFlags(androidx.media3.datasource.cache.CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

                        val effectiveDataSourceFactory = androidx.media3.datasource.DataSource.Factory {
                            val upstream = cacheDataSourceFactory.createDataSource()
                            object : androidx.media3.datasource.DataSource {
                                private var activeSource: androidx.media3.datasource.DataSource = upstream
                                override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
                                    upstream.addTransferListener(transferListener)
                                }
                                override fun open(dataSpec: androidx.media3.datasource.DataSpec): Long {
                                    val uriStr = dataSpec.uri.toString()
                                    val isPlaylist = uriStr == streamUrl || uriStr.contains(".m3u8") || uriStr.contains("index_preview")
                                    val matchedBytes = if (isPlaylist) {
                                        CastleNetworkClient.getInMemoryPlaylist(uriStr)
                                            ?: CastleNetworkClient.getInMemoryPlaylist(streamUrl)
                                    } else null
                                    activeSource = if (matchedBytes != null) {
                                        androidx.media3.datasource.ByteArrayDataSource(matchedBytes)
                                    } else upstream
                                    return activeSource.open(dataSpec)
                                }
                                override fun read(buffer: ByteArray, offset: Int, length: Int): Int = activeSource.read(buffer, offset, length)
                                override fun getUri(): Uri? = activeSource.uri
                                override fun getResponseHeaders(): Map<String, List<String>> = activeSource.responseHeaders
                                override fun close() { activeSource.close() }
                            }
                        }

                        val mediaItemBuilder = MediaItem.Builder().setUri(Uri.parse(streamUrl))
                        val subConfigs = mutableListOf<MediaItem.SubtitleConfiguration>()
                        cachedInlineSubTracks.forEach { tr ->
                            if (tr.file.exists() && tr.file.length() > 0L) {
                                val mime = if (tr.format.equals("vtt", true)) MimeTypes.TEXT_VTT else MimeTypes.APPLICATION_SUBRIP
                                subConfigs.add(
                                    MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(tr.file))
                                        .setMimeType(mime)
                                        .setLanguage(tr.languageCode)
                                        .setLabel(tr.displayLabel)
                                        .build()
                                )
                            }
                        }
                        if (subConfigs.isEmpty()) {
                            val subUrl = viewModel.selectedSubtitle?.url
                            if (!subUrl.isNullOrEmpty() && !subUrl.startsWith("hls_text:")) {
                                val mime = if (subUrl.endsWith(".vtt", true)) MimeTypes.TEXT_VTT else MimeTypes.APPLICATION_SUBRIP
                                subConfigs.add(
                                    MediaItem.SubtitleConfiguration.Builder(Uri.parse(subUrl))
                                        .setMimeType(mime)
                                        .setLanguage(viewModel.selectedSubtitle?.language ?: "en")
                                        .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                                        .build()
                                )
                            }
                        }
                        if (subConfigs.isNotEmpty()) {
                            mediaItemBuilder.setSubtitleConfigurations(subConfigs)
                        }

                        val mediaSource = androidx.media3.exoplayer.source.DefaultMediaSourceFactory(
                            effectiveDataSourceFactory,
                            androidx.media3.extractor.DefaultExtractorsFactory()
                        ).createMediaSource(mediaItemBuilder.build())

                        val startPos = pendingSeekRestoreMs ?: viewModel.playbackProgressMs.coerceAtLeast(0L)
                        pendingSeekRestoreMs = null
                        inlineExoPlayer.setMediaSource(mediaSource, startPos)
                        inlineExoPlayer.prepare()
                        inlineExoPlayer.playWhenReady = true
                    }
                }

                LaunchedEffect(selectedCachedSubPath, viewModel.selectedSubtitle, cachedInlineSubTracks) {
                    val activePath = selectedCachedSubPath
                    if (!activePath.isNullOrBlank()) {
                        val chosen = cachedInlineSubTracks.firstOrNull { it.file.absolutePath == activePath }
                        inlineExoPlayer.trackSelectionParameters = inlineExoPlayer.trackSelectionParameters
                            .buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                            .setPreferredTextLanguage(chosen?.languageCode ?: "en")
                            .build()
                    } else if (viewModel.selectedSubtitle != null) {
                        inlineExoPlayer.trackSelectionParameters = inlineExoPlayer.trackSelectionParameters
                            .buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                            .setPreferredTextLanguage(viewModel.selectedSubtitle?.language ?: "en")
                            .build()
                    } else {
                        inlineExoPlayer.trackSelectionParameters = inlineExoPlayer.trackSelectionParameters
                            .buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                            .build()
                    }
                }

                AndroidView(
                    factory = { ctx ->
                        val view = LayoutInflater.from(ctx).inflate(R.layout.texture_player_view, null) as PlayerView
                        inlinePlayerViewRef = view
                        view.player = inlineExoPlayer
                        view.useController = false
                        view.resizeMode = inlineResizeMode
                        view.keepScreenOn = true
                        view.subtitleView?.visibility = android.view.View.VISIBLE
                        view
                    },
                    update = { view ->
                        if (view.player !== inlineExoPlayer) view.player = inlineExoPlayer
                        view.resizeMode = inlineResizeMode
                    },
                    modifier = Modifier.fillMaxSize()
                )

                if (isInlineAudioOnly) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.92f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Outlined.Headset, contentDescription = null, tint = OneUiBlue, modifier = Modifier.size(34.dp))
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("Audio-Only Mode", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // Gesture Layer on Inline 16:9 Player
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(isInlineActive) {
                            detectTapGestures(
                                onTap = {
                                    if (activeRightDrawer != VishaRightDrawer.NONE || isInlineControllerVisible) {
                                        activeRightDrawer = VishaRightDrawer.NONE
                                        isInlineControllerVisible = false
                                    } else {
                                        isInlineControllerVisible = true
                                        inlineHudInteractionToken = System.currentTimeMillis()
                                    }
                                },
                                onDoubleTap = { offset ->
                                    val w = size.width.toFloat()
                                    when {
                                        offset.x < w * 0.35f -> {
                                            val target = (inlineExoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                            inlineExoPlayer.seekTo(target)
                                            inlineProgressMs = target
                                            inlineDoubleTapSide = "left"
                                            inlineDoubleTapText = "-10s"
                                            inlineGestureAnimTrigger = System.currentTimeMillis()
                                        }
                                        offset.x > w * 0.65f -> {
                                            val dur = inlineExoPlayer.duration.coerceAtLeast(0L)
                                            val target = if (dur > 0L) (inlineExoPlayer.currentPosition + 10_000L).coerceAtMost(dur) else inlineExoPlayer.currentPosition + 10_000L
                                            inlineExoPlayer.seekTo(target)
                                            inlineProgressMs = target
                                            inlineDoubleTapSide = "right"
                                            inlineDoubleTapText = "+10s"
                                            inlineGestureAnimTrigger = System.currentTimeMillis()
                                        }
                                        else -> {
                                            if (inlineExoPlayer.isPlaying) {
                                                inlineExoPlayer.pause()
                                                inlineDoubleTapText = "Paused"
                                            } else {
                                                inlineExoPlayer.play()
                                                inlineDoubleTapText = "Playing"
                                            }
                                            inlineDoubleTapSide = "center"
                                            inlineGestureAnimTrigger = System.currentTimeMillis()
                                        }
                                    }
                                }
                            )
                        }
                )

                if (inlineDoubleTapSide != null && inlineDoubleTapText != null) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = when (inlineDoubleTapSide) {
                            "left" -> Alignment.CenterStart
                            "right" -> Alignment.CenterEnd
                            else -> Alignment.Center
                        }
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.72f),
                            modifier = Modifier.padding(horizontal = 24.dp)
                        ) {
                            Text(
                                text = inlineDoubleTapText.orEmpty(),
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = isInlineControllerVisible,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.fillMaxSize()
                ) {
                    val fitLabel = when (inlineResizeMode) {
                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom"
                        AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Stretch"
                        else -> "Fit"
                    }
                    val epLabel = if (subject.isTvShow) {
                        viewModel.currentEpisode?.let { "S${it.seasonNumber} E${it.episodeNumber.toString().padStart(2, '0')}" }
                    } else null

                    VishaPlayerHud(
                        title = subject.name,
                        subtitleInfo = epLabel,
                        isPlaying = isInlinePlaying,
                        isBuffering = isInlineBuffering,
                        isFullscreen = false,
                        isMuted = isInlineMuted,
                        isAudioOnly = isInlineAudioOnly,
                        currentSpeed = inlineSpeed,
                        resizeLabel = fitLabel,
                        currentPositionMs = inlineProgressMs,
                        durationMs = inlineDurationMs,
                        isSeeking = isInlineSeeking,
                        seekPositionMs = inlineSeekPosMs,
                        forYouThumbs = emptyList(),
                        showCastButton = false,
                        showRotateButton = true,
                        showEpisodesButton = false,
                        onBackClick = {
                            SubtitleCacheManager.clearSessionSubtitles(context, inlineSubSessionId)
                            viewModel.stopInlinePlayback()
                        },
                        onOpenCcDrawer = {
                            isInlineControllerVisible = true
                            activeRightDrawer = VishaRightDrawer.SUBTITLE
                        },
                        onOpenToolsDrawer = {
                            isInlineControllerVisible = true
                            activeRightDrawer = VishaRightDrawer.TOOLS
                        },
                        onRewind10 = {
                            val t = (inlineExoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                            inlineExoPlayer.seekTo(t)
                            inlineProgressMs = t
                        },
                        onTogglePlayPause = {
                            if (inlineExoPlayer.isPlaying) {
                                inlineExoPlayer.pause()
                                isInlinePlaying = false
                            } else {
                                inlineExoPlayer.play()
                                isInlinePlaying = true
                            }
                        },
                        onForward10 = {
                            val dur = inlineExoPlayer.duration.coerceAtLeast(0L)
                            val t = if (dur > 0L) (inlineExoPlayer.currentPosition + 10_000L).coerceAtMost(dur) else inlineExoPlayer.currentPosition + 10_000L
                            inlineExoPlayer.seekTo(t)
                            inlineProgressMs = t
                        },
                        onSeek = { inlineSeekPosMs = it },
                        onSeekFinished = { targetMs ->
                            lastInlineSeekTime = System.currentTimeMillis()
                            inlineProgressMs = targetMs
                            inlineExoPlayer.seekTo(targetMs)
                        },
                        onSeekingChanged = { seeking, ms, _ ->
                            isInlineSeeking = seeking
                            if (seeking) isInlineControllerVisible = true
                            inlineSeekPosMs = ms
                        },
                        onLockClick = { isInlineControllerVisible = false },
                        onToggleMute = { isInlineMuted = !isInlineMuted },
                        onRotateClick = {
                            val curPos = inlineExoPlayer.currentPosition.coerceAtLeast(0L)
                            viewModel.expandInlineToFullscreen(curPos)
                        },
                        onCycleAspect = {
                            inlineResizeMode = when (inlineResizeMode) {
                                AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                            }
                            inlinePlayerViewRef?.resizeMode = inlineResizeMode
                        },
                        onCycleSpeed = {
                            val next = when (inlineSpeed) {
                                1.0f -> 1.25f
                                1.25f -> 1.5f
                                1.5f -> 2.0f
                                else -> 1.0f
                            }
                            inlineSpeed = next
                            inlineExoPlayer.setPlaybackSpeed(next)
                        },
                        onToggleAudioOnly = { isInlineAudioOnly = !isInlineAudioOnly },
                        onPipClick = {
                            if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                activity.enterPictureInPictureMode(
                                    android.app.PictureInPictureParams.Builder().build()
                                )
                            }
                        },
                        onSelectThumbItem = {},
                        onInteraction = {
                            inlineHudInteractionToken = System.currentTimeMillis()
                        }
                    )
                }
            }
        }

        // 2. SCROLLABLE MOVIEBOX-STYLE DETAIL BODY BELOW PINNED 16:9 VIEWPORT
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(ObsidianDark),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            // Title + Info > + Compact Metadata Strip
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = subject.name,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showInfoExpanded = !showInfoExpanded }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                .testTag("detail_info_toggle")
                        ) {
                            Text(
                                text = if (showInfoExpanded) "Less" else "Info",
                                color = TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Icon(
                                imageVector = if (showInfoExpanded) Icons.Filled.KeyboardArrowDown else Icons.Filled.ChevronRight,
                                contentDescription = "Info",
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Rating | Year | Duration | Genres | Seasons strip matching Screenshot 6
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (subject.isTvShow) Icons.Outlined.Tv else Icons.Outlined.Movie,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(15.dp)
                        )

                        val ratingVal = subject.rating?.trim()?.takeIf {
                            it.isNotBlank() && it != "0" && it != "0.0" && !it.equals("Not available", true)
                        }
                        if (ratingVal != null) {
                            Text("|", color = TextSecondary.copy(alpha = 0.45f), fontSize = 12.sp)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Star,
                                    contentDescription = "Rating",
                                    tint = Color(0xFFF5C518),
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(ratingVal, color = Color(0xFFF5C518), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        val metaTokens = buildList {
                            subject.year?.takeIf { it.isNotBlank() && it != "Not available" }?.let { add(it) }
                            subject.duration?.takeIf { it.isNotBlank() && it != "Not available" }?.let { add(it) }
                            if (subject.genres.isNotEmpty()) add(subject.genres.take(2).joinToString(", "))
                            if (subject.isTvShow && subject.totalSeasons > 0) {
                                add("${subject.totalSeasons} season${if (subject.totalSeasons > 1) "s" else ""}")
                            }
                        }
                        metaTokens.forEach { token ->
                            Text("|", color = TextSecondary.copy(alpha = 0.45f), fontSize = 12.sp)
                            Text(token, color = TextSecondary, fontSize = 12.5.sp)
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Horizontal Capsule Action Pills: Add to list | Share | Download | View downloads
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DetailCapsulePill(
                            icon = if (isFav) Icons.Filled.PlaylistAddCheck else Icons.Filled.PlaylistAdd,
                            label = if (isFav) "In list" else "Add to list",
                            highlighted = isFav,
                            testTag = "detail_add_to_list",
                            onClick = { viewModel.toggleFavorite(subject) }
                        )

                        DetailCapsulePill(
                            icon = Icons.Outlined.Share,
                            label = "Share",
                            highlighted = false,
                            testTag = "detail_share_button",
                            onClick = {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, "Watch ${subject.name} on DMXplay+")
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Share ${subject.name}"))
                            }
                        )

                        DetailCapsulePill(
                            icon = Icons.Outlined.Download,
                            label = "Download",
                            highlighted = false,
                            testTag = "detail_download_button",
                            onClick = {
                                if ((viewModel.isCastle || viewModel.isAniFam) && !viewModel.refreshPremiumUnlockStatus()) {
                                    viewModel.showSupportDialog = true
                                } else if (!subject.isTvShow) {
                                    viewModel.downloadMovieDirect(context, subject)
                                } else {
                                    val targetEp = viewModel.currentEpisode ?: viewModel.episodesList.firstOrNull()
                                    if (targetEp != null) {
                                        viewModel.downloadSingleEpisode(context, subject, targetEp)
                                    } else {
                                        Toast.makeText(context, "Episodes still loading...", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        )

                        DetailCapsulePill(
                            icon = Icons.Outlined.DownloadForOffline,
                            label = "View downloads",
                            highlighted = false,
                            testTag = "detail_view_downloads",
                            onClick = {
                                viewModel.stopInlinePlayback()
                                viewModel.pendingNavTabRequest = "download"
                                viewModel.selectedSubject = null
                            }
                        )
                    }

                    // Expandable Info + Cast & Crew drawer
                    AnimatedVisibility(visible = showInfoExpanded) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 14.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(ObsidianCard)
                                .padding(14.dp)
                        ) {
                            Text(
                                text = subject.description.ifBlank { "No synopsis available for this title." },
                                fontSize = 13.sp,
                                color = TextSecondary,
                                lineHeight = 19.sp
                            )
                            if (subject.cast.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(14.dp))
                                Text(
                                    text = if (viewModel.isAniFam) "Characters" else "Cast & Crew",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary,
                                    modifier = Modifier.padding(bottom = 8.dp)
                                )
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(subject.cast) { actor ->
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier
                                                .width(72.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    viewModel.openActorProfile(
                                                        actorName = actor.name,
                                                        avatarHint = actor.avatar
                                                    )
                                                }
                                                .padding(vertical = 4.dp)
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = Color(0xFF1E242E),
                                                modifier = Modifier.size(54.dp)
                                            ) {
                                                if (actor.avatar.isNotBlank()) {
                                                    AsyncImage(
                                                        model = actor.avatar,
                                                        contentDescription = actor.name,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                } else {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(Icons.Filled.Person, contentDescription = null, tint = TextSecondary)
                                                    }
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = actor.name,
                                                fontSize = 11.sp,
                                                color = TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Resources Section: Audio Dub Dropdown + Season Dropdown + Numbered Episode Chips (All | 01 | 02 | 03...)
            item {
                val effectiveDetectors = remember(subject.resourceDetectors, subject.dubs) {
                    subject.resourceDetectors.ifEmpty {
                        subject.dubs.map { com.example.data.model.ResourceDetector(it, it) }
                    }
                }
                val hasResourcesRow = effectiveDetectors.isNotEmpty() || subject.isTvShow

                if (hasResourcesRow) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Resources",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            val dubText = viewModel.selectedResource?.name
                                ?: subject.dubs.firstOrNull()
                                ?: "Original Audio"
                            Text(
                                text = dubText,
                                fontSize = 12.sp,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (effectiveDetectors.isNotEmpty()) {
                                Box {
                                    Surface(
                                        onClick = { resourceMenuExpanded = true },
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color(0xFF1A2026),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = viewModel.selectedResource?.name ?: effectiveDetectors.first().name,
                                                color = TextPrimary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    DropdownMenu(
                                        expanded = resourceMenuExpanded,
                                        onDismissRequest = { resourceMenuExpanded = false }
                                    ) {
                                        effectiveDetectors.forEach { det ->
                                            DropdownMenuItem(
                                                text = { Text(det.name) },
                                                onClick = {
                                                    resourceMenuExpanded = false
                                                    viewModel.selectLanguageResource(det)
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            if (subject.isTvShow && !viewModel.isAniFam) {
                                val seasons = viewModel.seasonsList.ifEmpty {
                                    (1..subject.totalSeasons.coerceAtLeast(1)).toList()
                                }
                                Box {
                                    Surface(
                                        onClick = { seasonMenuExpanded = true },
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color(0xFF1A2026),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Season ${viewModel.selectedSeason.toString().padStart(2, '0')}",
                                                color = TextPrimary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                    DropdownMenu(
                                        expanded = seasonMenuExpanded,
                                        onDismissRequest = { seasonMenuExpanded = false }
                                    ) {
                                        seasons.forEach { s ->
                                            DropdownMenuItem(
                                                text = { Text("Season ${s.toString().padStart(2, '0')}") },
                                                onClick = {
                                                    seasonMenuExpanded = false
                                                    viewModel.loadEpisodesForSeason(s)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (subject.isTvShow) {
                            Spacer(modifier = Modifier.height(12.dp))
                            if (viewModel.isLoadingEpisodes) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    DmxWaveformLoader(caption = "Loading episodes...")
                                }
                            } else if (viewModel.episodesList.isNotEmpty()) {
                                val activeEpId = (viewModel.currentEpisode ?: viewModel.episodesList.first()).episodeId
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    item {
                                        Surface(
                                            onClick = { showAllEpisodesSheet = true },
                                            shape = RoundedCornerShape(10.dp),
                                            color = Color(0xFF1D2228),
                                            modifier = Modifier.size(width = 58.dp, height = 46.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text("All", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                    items(viewModel.episodesList, key = { it.episodeId }) { ep ->
                                        val isCurrent = isInlineActive && ep.episodeId == activeEpId
                                        Surface(
                                            onClick = {
                                                if ((viewModel.isCastle || viewModel.isAniFam) && !viewModel.refreshPremiumUnlockStatus()) {
                                                    viewModel.showSupportDialog = true
                                                } else {
                                                    viewModel.selectEpisode(ep, inline = true)
                                                }
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (isCurrent) Color(0xFF0B3A38) else Color(0xFF1D2228),
                                            border = if (isCurrent) BorderStroke(1.2.dp, Color(0xFF10B981)) else null,
                                            modifier = Modifier.size(width = 58.dp, height = 46.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = ep.episodeNumber.toString().padStart(2, '0'),
                                                    color = if (isCurrent) Color(0xFF10B981) else TextPrimary,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                Text(
                                    text = "No episodes available for this season.",
                                    color = TextSecondary,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(18.dp))
                    }
                }
            }

            // "For you" | "Comments" Tab Switcher matching Screenshot 6
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(26.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clickable { activeBottomTab = "FOR_YOU" }
                            .testTag("detail_for_you_tab")
                    ) {
                        Text(
                            text = "For you",
                            fontSize = 15.sp,
                            fontWeight = if (activeBottomTab == "FOR_YOU") FontWeight.Bold else FontWeight.Medium,
                            color = if (activeBottomTab == "FOR_YOU") TextPrimary else TextSecondary
                        )
                        Spacer(modifier = Modifier.height(5.dp))
                        Box(
                            modifier = Modifier
                                .width(42.dp)
                                .height(2.5.dp)
                                .background(if (activeBottomTab == "FOR_YOU") Color.White else Color.Transparent, CircleShape)
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clickable { activeBottomTab = "COMMENTS" }
                            .testTag("detail_comments_tab")
                    ) {
                        Row(verticalAlignment = Alignment.Top) {
                            Text(
                                text = "Comments(${activeComments.size})",
                                fontSize = 15.sp,
                                fontWeight = if (activeBottomTab == "COMMENTS") FontWeight.Bold else FontWeight.Medium,
                                color = if (activeBottomTab == "COMMENTS") TextPrimary else TextSecondary
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .background(Color(0xFFEF4444), CircleShape)
                            )
                        }
                        Spacer(modifier = Modifier.height(5.dp))
                        Box(
                            modifier = Modifier
                                .width(64.dp)
                                .height(2.5.dp)
                                .background(if (activeBottomTab == "COMMENTS") Color.White else Color.Transparent, CircleShape)
                        )
                    }
                }
            }

            if (activeBottomTab == "FOR_YOU") {
                val forYouList = (viewModel.detailRecommendations.ifEmpty { trendingFallback })
                    .filter { it.id != subject.id }
                    .distinctBy { it.id }
                val rows = forYouList.chunked(3)
                items(rows) { rowItems ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEach { rec ->
                            DetailPosterGridTile(
                                movie = rec,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    viewModel.stopInlinePlayback()
                                    viewModel.selectSubject(rec)
                                }
                            )
                        }
                        repeat(3 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            } else {
                // Comments Tab: Composer + Thread
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = commentDraft,
                            onValueChange = { commentDraft = it },
                            placeholder = { Text("Add a comment...", fontSize = 13.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f)
                        )
                        FilledIconButton(
                            onClick = {
                                val text = commentDraft.trim()
                                if (text.isNotEmpty()) {
                                    val newItem = DetailCommentItem(
                                        id = "c_${System.currentTimeMillis()}",
                                        author = "You",
                                        timeAgo = "Just now",
                                        body = text
                                    )
                                    commentsMap[subject.id] = listOf(newItem) + activeComments
                                    commentDraft = ""
                                }
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Post Comment")
                        }
                    }
                }

                items(activeComments, key = { it.id }) { comment ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ObsidianCard,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(comment.author, color = OneUiBlue, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                Text(comment.timeAgo, color = TextSecondary, fontSize = 11.sp)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(comment.body, color = TextPrimary, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }

    // All Episodes Bottom Sheet with individual Play + Download icons
    if (showAllEpisodesSheet && subject.isTvShow) {
        ModalBottomSheet(
            onDismissRequest = { showAllEpisodesSheet = false },
            containerColor = Color(0xFF12171E)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    text = "${subject.name} • Season ${viewModel.selectedSeason}",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.heightIn(max = 420.dp)
                ) {
                    items(viewModel.episodesList, key = { it.episodeId }) { ep ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(ObsidianCard)
                                .clickable {
                                    showAllEpisodesSheet = false
                                    if ((viewModel.isCastle || viewModel.isAniFam) && !viewModel.refreshPremiumUnlockStatus()) {
                                        viewModel.showSupportDialog = true
                                    } else {
                                        viewModel.selectEpisode(ep, inline = true)
                                    }
                                }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = ep.stillPath.ifEmpty { subject.poster },
                                contentDescription = ep.title,
                                contentScale = ContentScale.Crop,
                                placeholder = ColorPainter(Color.DarkGray),
                                error = ColorPainter(Color.DarkGray),
                                modifier = Modifier
                                    .size(width = 78.dp, height = 48.dp)
                                    .clip(RoundedCornerShape(6.dp))
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Episode ${ep.episodeNumber}", color = AccentAmber, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                Text(ep.title, color = TextPrimary, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(
                                onClick = {
                                    if ((viewModel.isCastle || viewModel.isAniFam) && !viewModel.refreshPremiumUnlockStatus()) {
                                        viewModel.showSupportDialog = true
                                    } else {
                                        viewModel.downloadSingleEpisode(context, subject, ep)
                                    }
                                }
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = "Download Episode", tint = TextPrimary)
                            }
                        }
                    }
                }
            }
        }
    }

    // Inline Player Right-Hand Tools Drawer
    VishaToolsSideDrawer(
        visible = isInlineActive && activeRightDrawer == VishaRightDrawer.TOOLS,
        isFullscreen = false,
        sleepTimerMinutes = sleepTimerMinutes,
        sleepRemainingMs = sleepRemainingMs,
        loopMode = loopMode,
        isEqActive = AudioPlayerManager.eqEnabled,
        isFavourite = isFav,
        showDeleteAction = false,
        onSelectTimerMinutes = { sleepTimerMinutes = it },
        onSelectLoopMode = { loopMode = it },
        onAudioTrackClick = {
            activeRightDrawer = VishaRightDrawer.NONE
            resourceMenuExpanded = true
        },
        onEqualizerClick = {
            activeRightDrawer = VishaRightDrawer.NONE
            showEqualizerDialog = true
        },
        onFavouriteClick = { viewModel.toggleFavorite(subject) },
        onShareClick = {
            activeRightDrawer = VishaRightDrawer.NONE
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, "Watch ${subject.name} on DMXplay+")
            }
            context.startActivity(Intent.createChooser(shareIntent, "Share ${subject.name}"))
        },
        onInfoClick = {
            activeRightDrawer = VishaRightDrawer.NONE
            showInfoDialog = true
        },
        onGestureClick = {
            activeRightDrawer = VishaRightDrawer.NONE
            showGestureDialog = true
        },
        onSecondaryActionClick = {
            activeRightDrawer = VishaRightDrawer.NONE
            if (!subject.isTvShow) {
                viewModel.downloadMovieDirect(context, subject)
            } else {
                val ep = viewModel.currentEpisode ?: viewModel.episodesList.firstOrNull()
                if (ep != null) viewModel.downloadSingleEpisode(context, subject, ep)
            }
        },
        secondaryActionLabel = "Download",
        secondaryActionIcon = Icons.Outlined.Download,
        onDeleteOrDismissClick = {
            activeRightDrawer = VishaRightDrawer.NONE
            viewModel.expandInlineToFullscreen(inlineProgressMs)
        },
        onDismiss = {
            activeRightDrawer = VishaRightDrawer.NONE
            isInlineControllerVisible = false
        }
    )

    // Inline Player Right-Hand Subtitle Drawer (`CC`)
    val inlineSubtitleOptions = remember(cachedInlineSubTracks, playInfo?.subTitleList, selectedCachedSubPath, viewModel.selectedSubtitle) {
        val cachedOpts = cachedInlineSubTracks.map { tr ->
            VishaSubtitleOption(
                id = "cached_${tr.file.absolutePath}",
                label = tr.displayLabel,
                languageCode = tr.languageCode,
                isSelected = selectedCachedSubPath == tr.file.absolutePath,
                badge = "Cached (${tr.sourceTag})"
            )
        }
        val provOpts = (playInfo?.subTitleList ?: emptyList())
            .filter { p -> cachedInlineSubTracks.none { it.displayLabel.equals(p.language, true) } }
            .map { p ->
                VishaSubtitleOption(
                    id = "prov_${p.language}_${p.url}",
                    label = p.language,
                    languageCode = p.language,
                    isSelected = selectedCachedSubPath == null && viewModel.selectedSubtitle?.url == p.url,
                    badge = if (p.url.startsWith("hls_text:")) "Embedded" else "Online"
                )
            }
        cachedOpts + provOpts
    }

    VishaSubtitleSideDrawer(
        visible = isInlineActive && activeRightDrawer == VishaRightDrawer.SUBTITLE,
        isFullscreen = false,
        subtitleOptions = inlineSubtitleOptions,
        isDownloadingSubtitles = isDownloadingSub,
        statusMessage = subStatusMsg,
        onSelectSubtitleOption = { opt ->
            if (opt == null) {
                selectedCachedSubPath = null
                viewModel.selectedSubtitle = null
            } else if (opt.id.startsWith("cached_")) {
                selectedCachedSubPath = opt.id.removePrefix("cached_")
                viewModel.selectedSubtitle = playInfo?.subTitleList?.firstOrNull {
                    it.language.equals(opt.label, true)
                } ?: SubtitleItem(language = opt.label, url = "")
            } else {
                selectedCachedSubPath = null
                viewModel.selectedSubtitle = playInfo?.subTitleList?.firstOrNull { "prov_${it.language}_${it.url}" == opt.id }
            }
            isInlineControllerVisible = false
        },
        onDownloadLanguageCode = { langCode ->
            detailScope.launch {
                isDownloadingSub = true
                subStatusMsg = null
                val downloaded = SubtitleCacheManager.fetchSubtitleTrackOnDemand(
                    context = context,
                    sessionId = inlineSubSessionId,
                    title = subject.name,
                    isTvShow = subject.isTvShow,
                    season = viewModel.currentEpisode?.seasonNumber,
                    episode = viewModel.currentEpisode?.episodeNumber,
                    languageCode = langCode
                )
                isDownloadingSub = false
                if (downloaded != null) {
                    cachedInlineSubTracks = (cachedInlineSubTracks + downloaded).distinctBy { it.file.absolutePath }
                    selectedCachedSubPath = downloaded.file.absolutePath
                    pendingSeekRestoreMs = inlineProgressMs
                    inlineSubReloadToken++
                    subStatusMsg = "${downloaded.displayLabel} cached & active (deletes on exit)"
                } else {
                    subStatusMsg = "No $langCode subtitle found for this title"
                }
            }
        },
        onDismiss = {
            activeRightDrawer = VishaRightDrawer.NONE
            isInlineControllerVisible = false
        }
    )

    if (showEqualizerDialog) {
        EqualizerDialog(onDismiss = { showEqualizerDialog = false })
    }

    if (showInfoDialog) {
        AlertDialog(
            onDismissRequest = { showInfoDialog = false },
            containerColor = Color(0xFF141820),
            title = { Text(subject.name, color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Quality: ${viewModel.selectedStream?.quality ?: "Auto"}", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
                    Text("Position: ${formatVishaHms(inlineProgressMs)} / ${formatVishaHms(inlineDurationMs)}", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
                    Text("Subtitles: Auto-cached in English & device language", color = OneUiBlue, fontSize = 12.sp)
                }
            },
            confirmButton = { TextButton(onClick = { showInfoDialog = false }) { Text("Close") } }
        )
    }

    if (showGestureDialog) {
        AlertDialog(
            onDismissRequest = { showGestureDialog = false },
            containerColor = Color(0xFF141820),
            title = { Text("Player Gestures", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("• Single tap screen: Show / hide controls immediately", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
                    Text("• Double-tap left / right: Skip -10s / +10s", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
                    Text("• Tap Fullscreen button: Expand to landscape Visha player", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
                }
            },
            confirmButton = { TextButton(onClick = { showGestureDialog = false }) { Text("Got it") } }
        )
    }
}

@Composable
private fun DetailCapsulePill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    highlighted: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (highlighted) OneUiBlue.copy(alpha = 0.22f) else Color(0xFF1A2026),
        border = BorderStroke(1.dp, if (highlighted) OneUiBlue else Color.White.copy(alpha = 0.08f)),
        modifier = Modifier
            .height(38.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (highlighted) OneUiBlue else Color.White,
                modifier = Modifier.size(17.dp)
            )
            Text(
                text = label,
                color = if (highlighted) OneUiBlue else TextPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun DetailPosterGridTile(
    movie: MovieSubject,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(10.dp))
                .background(ObsidianCard)
        ) {
            val optimalPoster = remember(movie.poster) { ImageOptimizer.getOptimalUrl(movie.poster, 360) }
            AsyncImage(
                model = optimalPoster,
                contentDescription = movie.name,
                contentScale = ContentScale.Crop,
                placeholder = ColorPainter(Color(0xFF161B22)),
                error = ColorPainter(Color(0xFF161B22)),
                modifier = Modifier.fillMaxSize()
            )
            val langBadge = movie.dubs.firstOrNull()?.takeIf { it.isNotBlank() }
                ?: if (movie.isTvShow) "Series" else null
            if (langBadge != null) {
                Surface(
                    shape = RoundedCornerShape(5.dp),
                    color = Color.Black.copy(alpha = 0.68f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                ) {
                    Text(
                        text = langBadge,
                        color = Color.White,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(5.dp))
        Text(
            text = movie.name,
            color = TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
