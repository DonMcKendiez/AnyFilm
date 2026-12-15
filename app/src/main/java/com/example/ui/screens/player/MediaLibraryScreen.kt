package com.example.ui.screens.player

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.LocalPlaylistEntity
import com.example.player.AudioPlayerManager
import com.example.player.DeviceMediaRepository
import com.example.player.LocalAudioTrack
import com.example.player.LocalVideoItem
import com.example.tools.VideoToAudioConverter
import com.example.ui.components.DmxEmptyState
import com.example.ui.components.DmxWaveformLoader
import com.example.ui.components.formatTime
import com.example.ui.viewmodel.MovieViewModel
import kotlinx.coroutines.launch
import java.io.File

private enum class LibraryTab(val label: String) {
    SONGS("Songs"),
    VIDEOS("Videos"),
    SHORTS("Shorts"),
    PLAYLISTS("Playlists"),
    FOLDERS("Folders"),
    ARTISTS("Artists"),
    ALBUMS("Albums")
}

@Composable
fun MediaLibraryScreen(
    viewModel: MovieViewModel,
    onOpenEqualizer: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember(context) { DeviceMediaRepository(context) }

    val requiredPerms = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    var hasMediaPermission by remember {
        mutableStateOf(
            requiredPerms.all {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }
        )
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasMediaPermission = results.values.any { it } || requiredPerms.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    var activeSubTab by remember { mutableStateOf(LibraryTab.SONGS) }
    var filterQuery by remember { mutableStateOf("") }
    var isScanning by remember { mutableStateOf(false) }
    var audioTracks by remember { mutableStateOf<List<LocalAudioTrack>>(emptyList()) }
    var videoItems by remember { mutableStateOf<List<LocalVideoItem>>(emptyList()) }
    val playlists by repo.observePlaylists().collectAsState(initial = emptyList())

    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var addTrackTarget by remember { mutableStateOf<LocalAudioTrack?>(null) }
    var showEqDialog by remember { mutableStateOf(false) }
    var convertingTitle by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(hasMediaPermission) {
        isScanning = true
        audioTracks = repo.scanAudioTracks()
        videoItems = repo.scanVideos()
        isScanning = false
    }

    if (showEqDialog) {
        EqualizerDialog(onDismiss = { showEqDialog = false })
    }

    if (showCreatePlaylistDialog) {
        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("New Playlist", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    label = { Text("Playlist Name") },
                    singleLine = true,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newPlaylistName.isNotBlank()) {
                            scope.launch {
                                repo.createPlaylist(newPlaylistName)
                                newPlaylistName = ""
                                showCreatePlaylistDialog = false
                            }
                        }
                    },
                    shape = CircleShape
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylistDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (addTrackTarget != null) {
        AddToPlaylistDialog(
            track = addTrackTarget!!,
            playlists = playlists,
            onAdd = { pl ->
                scope.launch {
                    repo.addTrackToPlaylist(pl.id, addTrackTarget!!)
                    Toast.makeText(context, "Added to ${pl.name}", Toast.LENGTH_SHORT).show()
                    addTrackTarget = null
                }
            },
            onCreateNew = {
                addTrackTarget = null
                showCreatePlaylistDialog = true
            },
            onDismiss = { addTrackTarget = null }
        )
    }

    val filteredTracks = remember(audioTracks, filterQuery) {
        if (filterQuery.isBlank()) audioTracks
        else audioTracks.filter {
            it.title.contains(filterQuery, true) || it.artist.contains(filterQuery, true) || it.album.contains(filterQuery, true)
        }
    }
    val filteredVideos = remember(videoItems, filterQuery) {
        if (filterQuery.isBlank()) videoItems
        else videoItems.filter { it.title.contains(filterQuery, true) || it.folderName.contains(filterQuery, true) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // Header row: background-free dMCplay + Media Player title + Equalizer & Scan pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "Media Player",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "${audioTracks.size} songs • ${videoItems.size} videos offline",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalIconButton(
                    onClick = {
                        showEqDialog = true
                        onOpenEqualizer()
                    },
                    modifier = Modifier.testTag("library_eq_button")
                ) {
                    Icon(Icons.Filled.Equalizer, contentDescription = "Equalizer", tint = MaterialTheme.colorScheme.primary)
                }
                FilledTonalIconButton(
                    onClick = {
                        scope.launch {
                            isScanning = true
                            audioTracks = repo.scanAudioTracks()
                            videoItems = repo.scanVideos()
                            isScanning = false
                        }
                    }
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Rescan Device")
                }
            }
        }

        // Pill Search Field
        OutlinedTextField(
            value = filterQuery,
            onValueChange = { filterQuery = it },
            placeholder = { Text("Search songs, artists, videos, folders...") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Filter") },
            trailingIcon = {
                if (filterQuery.isNotEmpty()) {
                    IconButton(onClick = { filterQuery = "" }) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear")
                    }
                }
            },
            singleLine = true,
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("player_search_input")
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Lark-style sub-tab pills
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(LibraryTab.entries) { tab ->
                FilterChip(
                    selected = activeSubTab == tab,
                    onClick = { activeSubTab = tab },
                    label = { Text(tab.label, fontWeight = FontWeight.SemiBold) },
                    shape = CircleShape,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = Color.White,
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    border = null
                )
            }
        }

        if (!hasMediaPermission) {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Allow Device Media Access", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(
                            "Grant audio & video permission to load offline songs, folders, and videos.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Button(
                        onClick = { permLauncher.launch(requiredPerms) },
                        shape = CircleShape
                    ) {
                        Text("Allow", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (convertingTitle != null) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
            Text(
                text = "Extracting M4A audio: $convertingTitle...",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (isScanning) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                DmxWaveformLoader(caption = "Scanning offline library...")
            }
        } else {
            when (activeSubTab) {
                LibraryTab.SONGS -> {
                    if (filteredTracks.isEmpty()) {
                        DmxEmptyState(
                            title = "No Offline Songs Found",
                            subtitle = "Download music from Downloads or grant device audio access.",
                            actionLabel = if (!hasMediaPermission) "Grant Access" else "Rescan",
                            onAction = {
                                if (!hasMediaPermission) permLauncher.launch(requiredPerms)
                                else scope.launch { audioTracks = repo.scanAudioTracks() }
                            }
                        )
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Button(
                                        onClick = {
                                            AudioPlayerManager.shuffleEnabled = true
                                            AudioPlayerManager.playTracks(context, filteredTracks, filteredTracks.indices.random(), openFullPlayer = true)
                                        },
                                        shape = CircleShape,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Filled.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Shuffle Play", fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            AudioPlayerManager.shuffleEnabled = false
                                            AudioPlayerManager.playTracks(context, filteredTracks, 0, openFullPlayer = true)
                                        },
                                        shape = CircleShape,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Play All", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            itemsIndexed(filteredTracks, key = { _, t -> t.uri }) { idx, track ->
                                AudioTrackRow(
                                    track = track,
                                    isActive = AudioPlayerManager.currentTrack?.uri == track.uri,
                                    onClick = {
                                        AudioPlayerManager.playTracks(context, filteredTracks, idx, openFullPlayer = false)
                                    },
                                    onAddToPlaylist = { addTrackTarget = track }
                                )
                            }
                        }
                    }
                }

                LibraryTab.VIDEOS, LibraryTab.SHORTS -> {
                    val list = if (activeSubTab == LibraryTab.SHORTS) {
                        filteredVideos.filter { it.isShortVideo }
                    } else filteredVideos

                    if (list.isEmpty()) {
                        DmxEmptyState(
                            title = if (activeSubTab == LibraryTab.SHORTS) "No Short Videos" else "No Local Videos Found",
                            subtitle = "Offline MP4, MKV, and Status videos on your phone appear here.",
                            useMutedFace = true
                        )
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(list, key = { it.uri }) { video ->
                                VideoLibraryRow(
                                    video = video,
                                    onPlay = {
                                        val file = if (video.path.isNotBlank() && File(video.path).exists()) {
                                            File(video.path)
                                        } else null
                                        if (file != null) {
                                            viewModel.playingDownloadedFile = file
                                        } else {
                                            viewModel.playingDownloadedUri = video.uri to video.title
                                        }
                                    },
                                    onExtractAudio = {
                                        scope.launch {
                                            convertingTitle = video.title
                                            val res = VideoToAudioConverter.extractAudioToM4a(
                                                context = context,
                                                sourceUri = Uri.parse(video.uri),
                                                outputBaseName = video.title
                                            )
                                            convertingTitle = null
                                            res.onSuccess { out ->
                                                Toast.makeText(context, "Saved M4A: ${out.outputFile.name}", Toast.LENGTH_LONG).show()
                                                audioTracks = repo.scanAudioTracks()
                                            }.onFailure { err ->
                                                Toast.makeText(context, "Conversion failed: ${err.message}", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                LibraryTab.PLAYLISTS -> {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            Button(
                                onClick = { showCreatePlaylistDialog = true },
                                shape = CircleShape,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Create Playlist", fontWeight = FontWeight.Bold)
                            }
                        }
                        if (playlists.isEmpty()) {
                            item {
                                DmxEmptyState(
                                    title = "No Custom Playlists",
                                    subtitle = "Create a playlist and add songs using the + menu."
                                )
                            }
                        } else {
                            items(playlists, key = { it.id }) { pl ->
                                PlaylistSummaryCard(
                                    playlist = pl,
                                    repo = repo,
                                    allAudio = audioTracks,
                                    onPlayPlaylist = { tracks ->
                                        if (tracks.isNotEmpty()) {
                                            AudioPlayerManager.playTracks(context, tracks, 0, openFullPlayer = true)
                                        } else {
                                            Toast.makeText(context, "Playlist is empty", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    onDelete = {
                                        scope.launch { repo.deletePlaylist(pl.id) }
                                    }
                                )
                            }
                        }
                    }
                }

                LibraryTab.FOLDERS -> {
                    val grouped = remember(filteredTracks) { filteredTracks.groupBy { it.folderName } }
                    if (grouped.isEmpty()) {
                        DmxEmptyState(title = "No Audio Folders", subtitle = "No folders containing songs were discovered.")
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(grouped.keys.toList()) { folder ->
                                val itemsInFolder = grouped[folder].orEmpty()
                                GroupCardRow(
                                    icon = Icons.Filled.Folder,
                                    title = folder,
                                    subtitle = "${itemsInFolder.size} songs",
                                    onClick = { AudioPlayerManager.playTracks(context, itemsInFolder, 0, true) }
                                )
                            }
                        }
                    }
                }

                LibraryTab.ARTISTS -> {
                    val grouped = remember(filteredTracks) { filteredTracks.groupBy { it.artist } }
                    if (grouped.isEmpty()) {
                        DmxEmptyState(title = "No Artists", subtitle = "Scan offline songs to group by artist.")
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(grouped.keys.toList()) { artist ->
                                val list = grouped[artist].orEmpty()
                                GroupCardRow(
                                    icon = Icons.Filled.Person,
                                    title = artist,
                                    subtitle = "${list.size} songs",
                                    onClick = { AudioPlayerManager.playTracks(context, list, 0, true) }
                                )
                            }
                        }
                    }
                }

                LibraryTab.ALBUMS -> {
                    val grouped = remember(filteredTracks) { filteredTracks.groupBy { it.album } }
                    if (grouped.isEmpty()) {
                        DmxEmptyState(title = "No Albums", subtitle = "Scan offline songs to group by album.")
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(grouped.keys.toList()) { album ->
                                val list = grouped[album].orEmpty()
                                GroupCardRow(
                                    icon = Icons.Filled.Album,
                                    title = album,
                                    subtitle = "${list.size} songs • ${list.firstOrNull()?.artist.orEmpty()}",
                                    onClick = { AudioPlayerManager.playTracks(context, list, 0, true) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioTrackRow(
    track: LocalAudioTrack,
    isActive: Boolean,
    onClick: () -> Unit,
    onAddToPlaylist: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
            else MaterialTheme.colorScheme.surface
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                if (track.albumArtUri.isNotBlank()) {
                    AsyncImage(
                        model = track.albumArtUri,
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        error = painterResource(id = R.drawable.ic_dmx_badge),
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Image(
                        painter = painterResource(id = R.drawable.ic_dmx_badge),
                        contentDescription = track.title,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.5.sp,
                    color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${track.artist} • ${if (track.durationMs > 0) formatTime(track.durationMs) else "Audio"}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onAddToPlaylist) {
                Icon(Icons.Filled.PlaylistAdd, contentDescription = "Add to Playlist")
            }
        }
    }
}

@Composable
private fun VideoLibraryRow(
    video: LocalVideoItem,
    onPlay: () -> Unit,
    onExtractAudio: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onPlay() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 72.dp, height = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.PlayCircle, contentDescription = "Play Video", tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = video.title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${video.folderName} • ${if (video.durationMs > 0) formatTime(video.durationMs) else "Video"}",
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            FilledTonalIconButton(onClick = onExtractAudio) {
                Icon(Icons.Filled.AudioFile, contentDescription = "Convert to Audio")
            }
        }
    }
}

@Composable
private fun GroupCardRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = title, tint = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Filled.PlayArrow, contentDescription = "Play")
        }
    }
}

@Composable
private fun PlaylistSummaryCard(
    playlist: LocalPlaylistEntity,
    repo: DeviceMediaRepository,
    allAudio: List<LocalAudioTrack>,
    onPlayPlaylist: (List<LocalAudioTrack>) -> Unit,
    onDelete: () -> Unit
) {
    val refs by repo.observePlaylistTracks(playlist.id).collectAsState(initial = emptyList())
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                val resolved = refs.map { ref ->
                    allAudio.firstOrNull { it.uri == ref.trackUri } ?: LocalAudioTrack(
                        id = ref.trackUri.hashCode().toLong(),
                        uri = ref.trackUri,
                        path = "",
                        title = ref.title,
                        artist = ref.artist,
                        album = playlist.name,
                        albumId = 0L,
                        albumArtUri = "",
                        durationMs = ref.durationMs,
                        folderName = playlist.name,
                        sizeBytes = 0L,
                        dateAddedSec = 0L
                    )
                }
                onPlayPlaylist(resolved)
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.QueueMusic, contentDescription = playlist.name, tint = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(playlist.name, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text("${refs.size} tracks", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete Playlist")
            }
        }
    }
}

@Composable
private fun AddToPlaylistDialog(
    track: LocalAudioTrack,
    playlists: List<LocalPlaylistEntity>,
    onAdd: (LocalPlaylistEntity) -> Unit,
    onCreateNew: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Add \"${track.title}\" to Playlist", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (playlists.isEmpty()) {
                    Text("No playlists yet. Create one below!", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    playlists.forEach { pl ->
                        Button(
                            onClick = { onAdd(pl) },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(pl.name, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onCreateNew, shape = CircleShape) {
                Text("New Playlist")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
