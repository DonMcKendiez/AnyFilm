package com.example.ui.screens.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.R
import com.example.lyrics.SyncedLyricsView
import com.example.player.AudioPlayerManager
import com.example.player.RepeatModeState
import com.example.ui.components.OneUiSlider
import com.example.ui.components.formatTime
import com.example.ui.theme.OneUiBlueDark
import com.example.ui.theme.OneUiCyanAccent
import com.example.ui.theme.OneUiDeepBlue

@Composable
fun MiniAudioPlayerBar(
    onOpenFullPlayer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val track = AudioPlayerManager.currentTrack ?: return
    val progressFraction = if (AudioPlayerManager.durationMs > 0L) {
        (AudioPlayerManager.positionMs.toFloat() / AudioPlayerManager.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        onClick = onOpenFullPlayer,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("mini_audio_player_bar")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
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
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${track.artist} • ${track.album}",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(onClick = { AudioPlayerManager.togglePlayPause() }) {
                    Icon(
                        imageVector = if (AudioPlayerManager.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (AudioPlayerManager.isPlaying) "Pause" else "Play",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                IconButton(onClick = { AudioPlayerManager.skipNext() }) {
                    Icon(
                        imageVector = Icons.Filled.SkipNext,
                        contentDescription = "Next",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            LinearProgressIndicator(
                progress = { progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        }
    }
}

@Composable
fun NowPlayingOverlay(
    onDismiss: () -> Unit
) {
    val track = AudioPlayerManager.currentTrack ?: return
    val context = LocalContext.current
    var showLyricsMode by remember { mutableStateOf(false) }
    var showEqualizer by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        AudioPlayerManager.refreshPreferences(context)
    }

    BackHandler(onBack = onDismiss)

    if (showEqualizer) {
        EqualizerDialog(onDismiss = { showEqualizer = false })
    }

    if (showQueueSheet) {
        QueueDialog(onDismiss = { showQueueSheet = false })
    }

    if (showSleepDialog) {
        SleepTimerDialog(onDismiss = { showSleepDialog = false })
    }

    if (showSpeedDialog) {
        SpeedPickerDialog(onDismiss = { showSpeedDialog = false })
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            OneUiDeepBlue.copy(alpha = 0.92f),
                            Color(0xFF0A1329),
                            Color(0xFF04060D)
                        )
                    )
                )
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowDown,
                            contentDescription = "Minimize Player",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    // Pill switcher between Artwork & Synced Lyrics
                    Surface(
                        color = Color.White.copy(alpha = 0.14f),
                        shape = CircleShape
                    ) {
                        Row(modifier = Modifier.padding(4.dp)) {
                            val artSelected = !showLyricsMode
                            Surface(
                                onClick = { showLyricsMode = false },
                                color = if (artSelected) OneUiBlueDark else Color.Transparent,
                                shape = CircleShape
                            ) {
                                Text(
                                    text = "Player",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                            Surface(
                                onClick = {
                                    showLyricsMode = true
                                    AudioPlayerManager.loadLyricsForTrack(track)
                                },
                                color = if (!artSelected) OneUiBlueDark else Color.Transparent,
                                shape = CircleShape,
                                modifier = Modifier.testTag("lyrics_tab_pill")
                            ) {
                                Text(
                                    text = "Lyrics",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = { showEqualizer = true },
                        modifier = Modifier.testTag("open_equalizer_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Equalizer,
                            contentDescription = "Equalizer",
                            tint = Color.White
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Center Canvas: Artwork OR Live Spotify-style Synced Lyrics
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = showLyricsMode,
                        label = "art_lyrics_switch"
                    ) { lyricsVisible ->
                        if (lyricsVisible) {
                            SyncedLyricsView(
                                lyricsState = AudioPlayerManager.lyricsState,
                                currentPositionMs = AudioPlayerManager.positionMs,
                                animationStyle = AudioPlayerManager.lyricsAnimationStyle,
                                onSeekTo = { AudioPlayerManager.seekTo(it) },
                                onRefreshOnline = { AudioPlayerManager.loadLyricsForTrack(track, forceRefreshOnline = true) },
                                onGenerateWithAi = { AudioPlayerManager.generateAiLyricsForCurrent() },
                                onSaveEditedLines = { AudioPlayerManager.saveManualLyricsForCurrent(it) }
                            )
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Card(
                                    shape = RoundedCornerShape(28.dp),
                                    colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.08f)),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 12.dp),
                                    modifier = Modifier
                                        .sizeIn(maxWidth = 300.dp, maxHeight = 300.dp)
                                        .aspectRatio(1f)
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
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
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier.size(120.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Track Title + Artist + Favorite Heart
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${track.artist} • ${track.album}",
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val isLiked = AudioPlayerManager.likedUris.contains(track.uri)
                    IconButton(onClick = { AudioPlayerManager.toggleLikeCurrent() }) {
                        Icon(
                            imageVector = if (isLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = "Favorite Track",
                            tint = if (isLiked) Color(0xFFFF454F) else Color.White
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Sleek One UI Seekbar
                val totalMs = AudioPlayerManager.durationMs.coerceAtLeast(1L)
                OneUiSlider(
                    value = AudioPlayerManager.positionMs.coerceIn(0L, totalMs).toFloat(),
                    onValueChange = { AudioPlayerManager.seekTo(it.toLong()) },
                    valueRange = 0f..totalMs.toFloat(),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatTime(AudioPlayerManager.positionMs),
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 11.5.sp
                    )
                    Text(
                        text = formatTime(AudioPlayerManager.durationMs),
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 11.5.sp
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Main Transport Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    IconButton(onClick = { AudioPlayerManager.toggleShuffle() }) {
                        Icon(
                            imageVector = Icons.Filled.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (AudioPlayerManager.shuffleEnabled) OneUiCyanAccent else Color.White.copy(alpha = 0.6f)
                        )
                    }

                    IconButton(
                        onClick = { AudioPlayerManager.skipPrevious() },
                        modifier = Modifier.size(52.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SkipPrevious,
                            contentDescription = "Previous",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    Surface(
                        onClick = { AudioPlayerManager.togglePlayPause() },
                        shape = CircleShape,
                        color = OneUiBlueDark,
                        modifier = Modifier.size(66.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (AudioPlayerManager.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (AudioPlayerManager.isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = { AudioPlayerManager.skipNext() },
                        modifier = Modifier.size(52.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SkipNext,
                            contentDescription = "Next",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    IconButton(onClick = { AudioPlayerManager.cycleRepeatMode() }) {
                        Icon(
                            imageVector = when (AudioPlayerManager.repeatMode) {
                                RepeatModeState.ONE -> Icons.Filled.RepeatOne
                                else -> Icons.Filled.Repeat
                            },
                            contentDescription = "Repeat Mode",
                            tint = if (AudioPlayerManager.repeatMode != RepeatModeState.OFF) OneUiCyanAccent else Color.White.copy(alpha = 0.6f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Bottom Utility Pills (Speed, Sleep Timer, Queue, Lyrics Toggle)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { showSpeedDialog = true }) {
                        Text(
                            text = "${AudioPlayerManager.playbackSpeed}x",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp
                        )
                    }

                    TextButton(onClick = { showSleepDialog = true }) {
                        Icon(Icons.Filled.Bedtime, contentDescription = "Sleep Timer", tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        val sleepSec = AudioPlayerManager.sleepTimerRemainingSec
                        Text(
                            text = if (sleepSec > 0) "${sleepSec / 60}m" else "Sleep",
                            color = if (sleepSec > 0) OneUiCyanAccent else Color.White,
                            fontSize = 12.5.sp
                        )
                    }

                    TextButton(onClick = { showQueueSheet = true }) {
                        Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = "Queue", tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Queue (${AudioPlayerManager.queue.size})",
                            color = Color.White,
                            fontSize = 12.5.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text("Up Next Queue (${AudioPlayerManager.queue.size})", fontWeight = FontWeight.Bold)
        },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                itemsIndexed(AudioPlayerManager.queue) { idx, item ->
                    val active = idx == AudioPlayerManager.currentIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                else Color.Transparent
                            )
                            .clickable {
                                AudioPlayerManager.playAtIndex(idx)
                                onDismiss()
                            }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${idx + 1}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(26.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.artist,
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, shape = CircleShape) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun SleepTimerDialog(onDismiss: () -> Unit) {
    val options = listOf(0 to "Off", 15 to "15 min", 30 to "30 min", 45 to "45 min", 60 to "60 min", 90 to "90 min")
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Sleep Timer", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { (mins, label) ->
                    Button(
                        onClick = {
                            AudioPlayerManager.startSleepTimer(mins)
                            onDismiss()
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(label, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun SpeedPickerDialog(onDismiss: () -> Unit) {
    val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Playback Speed", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                speeds.forEach { sp ->
                    val selected = AudioPlayerManager.playbackSpeed == sp
                    Button(
                        onClick = {
                            AudioPlayerManager.setSpeed(sp)
                            onDismiss()
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("${sp}x", fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}
