package com.example.ui.screens.downloader

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.player.AudioPlayerManager
import com.example.player.DeviceMediaRepository
import com.example.player.LocalAudioTrack
import com.example.player.LocalVideoItem
import com.example.tools.YtDlpEngine
import com.example.ui.screens.player.formatVishaHms
import com.example.ui.theme.ObsidianCard
import com.example.ui.theme.ObsidianDark
import com.example.ui.theme.OneUiBlue
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.viewmodel.MovieViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceMediaScreen(
    viewModel: MovieViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember(context) { DeviceMediaRepository(context) }

    BackHandler { onBack() }

    val requiredPermissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    var hasMediaPermission by remember {
        mutableStateOf(
            requiredPermissions.all {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }
        )
    }

    var videos by remember { mutableStateOf<List<LocalVideoItem>>(emptyList()) }
    var audioTracks by remember { mutableStateOf<List<LocalAudioTrack>>(emptyList()) }
    var isScanning by remember { mutableStateOf(true) }
    var reloadTrigger by remember { mutableStateOf(0) }

    var mediaFilter by remember { mutableStateOf("ALL") } // ALL | VIDEOS | AUDIO
    var selectedFolder by remember { mutableStateOf("ALL") }
    var searchQuery by remember { mutableStateOf("") }

    val videoThumbCache = remember { mutableStateMapOf<String, Bitmap?>() }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasMediaPermission = grants.values.any { it } || requiredPermissions.any {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        reloadTrigger++
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { pickedUri: Uri? ->
        if (pickedUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    pickedUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val mime = (context.contentResolver.getType(pickedUri) ?: "").lowercase()
            val displayName = resolveUriDisplayName(context, pickedUri)
            val lowerName = displayName.lowercase()
            val isAudio = mime.startsWith("audio/") ||
                listOf(".mp3", ".m4a", ".aac", ".flac", ".wav", ".ogg", ".opus").any { lowerName.endsWith(it) }

            if (isAudio) {
                AudioPlayerManager.playSingleUri(context, pickedUri, displayName.substringBeforeLast('.'))
                AudioPlayerManager.isFullNowPlayingVisible = true
            } else {
                viewModel.playingDownloadedFile = null
                viewModel.playingDownloadedUri = pickedUri.toString() to displayName.substringBeforeLast('.')
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!hasMediaPermission) {
            permissionLauncher.launch(requiredPermissions)
        }
    }

    LaunchedEffect(reloadTrigger, hasMediaPermission) {
        isScanning = true
        val scannedVideos = repo.scanVideos()
        val scannedAudio = repo.scanAudioTracks()
        videos = scannedVideos
        audioTracks = scannedAudio
        isScanning = false
    }

    // Extract preview frame bitmaps for visible local videos off the main thread
    LaunchedEffect(videos) {
        withContext(Dispatchers.IO) {
            for (vid in videos.take(40)) {
                if (videoThumbCache.containsKey(vid.uri)) continue
                val bmp = extractVideoThumbBitmap(context, vid)
                videoThumbCache[vid.uri] = bmp
            }
        }
    }

    val folderNames = remember(videos, audioTracks, mediaFilter) {
        val src = when (mediaFilter) {
            "VIDEOS" -> videos.map { it.folderName }
            "AUDIO" -> audioTracks.map { it.folderName }
            else -> videos.map { it.folderName } + audioTracks.map { it.folderName }
        }
        listOf("ALL") + src.filter { it.isNotBlank() }.distinct().sorted()
    }

    val filteredVideos = remember(videos, mediaFilter, selectedFolder, searchQuery) {
        if (mediaFilter == "AUDIO") emptyList()
        else videos.filter { vid ->
            (selectedFolder == "ALL" || vid.folderName.equals(selectedFolder, true)) &&
                (searchQuery.isBlank() || vid.title.contains(searchQuery, true) || vid.folderName.contains(searchQuery, true))
        }
    }

    val filteredAudio = remember(audioTracks, mediaFilter, selectedFolder, searchQuery) {
        if (mediaFilter == "VIDEOS") emptyList()
        else audioTracks.filter { track ->
            (selectedFolder == "ALL" || track.folderName.equals(selectedFolder, true)) &&
                (searchQuery.isBlank() || track.title.contains(searchQuery, true) || track.artist.contains(searchQuery, true) || track.folderName.contains(searchQuery, true))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top Header + SAF "Pick File" Action
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("device_media_back")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Device Media",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextPrimary
                )
                Text(
                    text = "${videos.size} videos • ${audioTracks.size} audio files",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            }
            IconButton(
                onClick = { reloadTrigger++ },
                modifier = Modifier.testTag("device_media_refresh")
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh Media", tint = TextPrimary)
            }
            Button(
                onClick = { openDocumentLauncher.launch(arrayOf("video/*", "audio/*")) },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = OneUiBlue, contentColor = Color.White),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier
                    .height(38.dp)
                    .testTag("device_media_pick_file")
            ) {
                Icon(Icons.Filled.FolderOpen, contentDescription = "Pick File", modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Pick File", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Permission Prompt Banner (non-blocking, SAF Pick File always works)
        if (!hasMediaPermission) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF142436)),
                border = BorderStroke(1.dp, OneUiBlue.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Outlined.PermMedia, contentDescription = null, tint = OneUiBlue)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Allow media access to scan device folders",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Or tap Pick File above to open any video/audio immediately.",
                            color = TextSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                    TextButton(onClick = { permissionLauncher.launch(requiredPermissions) }) {
                        Text("Allow", color = OneUiBlue, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Search Field
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search device videos, songs, folders...", fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = TextSecondary) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear", tint = TextSecondary)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .testTag("device_media_search")
        )

        // All | Videos | Audio Tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "ALL" to "All (${videos.size + audioTracks.size})",
                "VIDEOS" to "Videos (${videos.size})",
                "AUDIO" to "Audio (${audioTracks.size})"
            ).forEach { (key, label) ->
                val selected = mediaFilter == key
                FilterChip(
                    selected = selected,
                    onClick = {
                        mediaFilter = key
                        selectedFolder = "ALL"
                    },
                    label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                    shape = CircleShape,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = OneUiBlue,
                        selectedLabelColor = Color.White,
                        containerColor = ObsidianCard,
                        labelColor = TextSecondary
                    ),
                    border = null
                )
            }
        }

        // Folder Filter Strip
        if (folderNames.size > 2) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(folderNames) { folder ->
                    val isSelected = selectedFolder.equals(folder, true)
                    Surface(
                        onClick = { selectedFolder = folder },
                        shape = CircleShape,
                        color = if (isSelected) Color.White else ObsidianCard
                    ) {
                        Text(
                            text = if (folder == "ALL") "All Folders" else folder,
                            color = if (isSelected) Color.Black else TextSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        if (isScanning) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = OneUiBlue)
            }
        } else if (filteredVideos.isEmpty() && filteredAudio.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Outlined.VideoLibrary, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(48.dp))
                    Text("No matching device media found", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(
                        text = "Tap Pick File to open any video or audio stored anywhere on your device.",
                        color = TextSecondary,
                        fontSize = 13.sp
                    )
                    Button(
                        onClick = { openDocumentLauncher.launch(arrayOf("video/*", "audio/*")) },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = OneUiBlue)
                    ) {
                        Text("Pick Video / Audio File")
                    }
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (filteredVideos.isNotEmpty()) {
                    item {
                        Text(
                            text = "VIDEOS (${filteredVideos.size})",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextSecondary,
                            letterSpacing = 1.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    items(filteredVideos, key = { "vid_${it.uri}_${it.path}" }) { vid ->
                        DeviceVideoCard(
                            video = vid,
                            thumbBitmap = videoThumbCache[vid.uri],
                            onClick = {
                                val file = vid.path.takeIf { it.isNotBlank() }?.let { File(it) }
                                if (file != null && file.exists()) {
                                    viewModel.playingDownloadedUri = null
                                    viewModel.playingDownloadedFile = file
                                } else {
                                    viewModel.playingDownloadedFile = null
                                    viewModel.playingDownloadedUri = vid.uri to vid.title
                                }
                            }
                        )
                    }
                }

                if (filteredAudio.isNotEmpty()) {
                    item {
                        Text(
                            text = "AUDIO & MUSIC (${filteredAudio.size})",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextSecondary,
                            letterSpacing = 1.sp,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    itemsIndexed(filteredAudio, key = { idx, tr -> "aud_${tr.id}_${tr.uri}_$idx" }) { idx, track ->
                        DeviceAudioCard(
                            track = track,
                            onClick = {
                                AudioPlayerManager.playTracks(
                                    context = context,
                                    tracks = filteredAudio,
                                    startIndex = idx,
                                    openFullPlayer = true
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceVideoCard(
    video: LocalVideoItem,
    thumbBitmap: Bitmap?,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 112.dp, height = 66.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                if (thumbBitmap != null) {
                    AsyncImage(
                        model = thumbBitmap,
                        contentDescription = video.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(Icons.Filled.Movie, contentDescription = null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(28.dp))
                }
                if (video.durationMs > 0L) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = Color.Black.copy(alpha = 0.76f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                    ) {
                        Text(
                            text = formatVishaHms(video.durationMs).removePrefix("00:"),
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = video.title,
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val sizeStr = YtDlpEngine.formatBytesHuman(video.sizeBytes)
                val resStr = if (video.width > 0 && video.height > 0) "${video.width}×${video.height}" else null
                val meta = listOfNotNull(video.folderName, resStr, sizeStr.ifBlank { null }).joinToString(" • ")
                Text(
                    text = meta,
                    color = TextSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            FilledTonalIconButton(onClick = onClick) {
                Icon(Icons.Filled.PlayArrow, contentDescription = "Play Video", tint = OneUiBlue)
            }
        }
    }
}

@Composable
private fun DeviceAudioCard(
    track: LocalAudioTrack,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(OneUiBlue.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                if (track.albumArtUri.isNotBlank()) {
                    AsyncImage(
                        model = track.albumArtUri,
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(Icons.Filled.MusicNote, contentDescription = null, tint = OneUiBlue, modifier = Modifier.size(26.dp))
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = track.title,
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val durStr = if (track.durationMs > 0L) formatVishaHms(track.durationMs).removePrefix("00:") else null
                val meta = listOfNotNull(track.artist, track.folderName, durStr).joinToString(" • ")
                Text(
                    text = meta,
                    color = TextSecondary,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(onClick = onClick) {
                Icon(Icons.Filled.PlayCircleFilled, contentDescription = "Play Audio", tint = OneUiBlue, modifier = Modifier.size(30.dp))
            }
        }
    }
}

private fun resolveUriDisplayName(context: android.content.Context, uri: Uri): String {
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val name = c.getString(idx)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "Device Media" } ?: "Device Media"
}

private fun extractVideoThumbBitmap(context: android.content.Context, video: LocalVideoItem): Bitmap? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && video.uri.startsWith("content://")) {
        val loaded = runCatching {
            context.contentResolver.loadThumbnail(Uri.parse(video.uri), Size(320, 180), null)
        }.getOrNull()
        if (loaded != null) return loaded
    }
    val retriever = MediaMetadataRetriever()
    return try {
        if (video.path.isNotBlank() && File(video.path).exists()) {
            retriever.setDataSource(video.path)
        } else {
            retriever.setDataSource(context, Uri.parse(video.uri))
        }
        retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
    } catch (_: Throwable) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}
