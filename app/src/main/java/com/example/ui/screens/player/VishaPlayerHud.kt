package com.example.ui.screens.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ui.screens.VideoProgressBar
import com.example.ui.theme.OneUiBlue
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class VishaLoopMode(val label: String) {
    REPEAT_ALL("Repeat All"),
    PLAY_ONCE("Play Once"),
    REPEAT_ONE("Repeat One"),
    SHUFFLE("Shuffle")
}

enum class VishaRightDrawer {
    NONE,
    TOOLS,
    SUBTITLE
}

data class VishaThumbItem(
    val id: String,
    val title: String,
    val thumbnailModel: Any?,
    val isSelected: Boolean = false
)

data class VishaSubtitleOption(
    val id: String,
    val label: String,
    val languageCode: String = "en",
    val isSelected: Boolean = false,
    val badge: String? = null
)

fun formatVishaHms(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
}

@Composable
fun rememberBatteryAndClockState(): Pair<Int, String> {
    val context = LocalContext.current
    var batteryPct by remember { mutableStateOf(100) }
    var clockText by remember {
        mutableStateOf(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()))
    }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent == null) return
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                if (level >= 0) {
                    batteryPct = ((level * 100f) / scale.toFloat()).toInt().coerceIn(0, 100)
                }
            }
        }
        val sticky = runCatching {
            context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        if (sticky != null) {
            val level = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = sticky.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            if (level >= 0) {
                batteryPct = ((level * 100f) / scale.toFloat()).toInt().coerceIn(0, 100)
            }
        }
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            clockText = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            delay(15_000L)
        }
    }

    return batteryPct to clockText
}

/**
 * Shared Visha-styled Fullscreen/Portrait Video Player HUD matching the user's attached Visha UI.
 */
@Composable
fun VishaPlayerHud(
    title: String,
    subtitleInfo: String? = null,
    isPlaying: Boolean,
    isBuffering: Boolean,
    isFullscreen: Boolean,
    isMuted: Boolean,
    isAudioOnly: Boolean,
    currentSpeed: Float,
    resizeLabel: String,
    currentPositionMs: Long,
    durationMs: Long,
    isSeeking: Boolean,
    seekPositionMs: Long,
    forYouThumbs: List<VishaThumbItem>,
    showCastButton: Boolean = false,
    isCastConnected: Boolean = false,
    showRotateButton: Boolean = true,
    showEpisodesButton: Boolean = false,
    seekPreviewContent: @Composable () -> Unit = {},
    onBackClick: () -> Unit,
    onCastClick: () -> Unit = {},
    onOpenCcDrawer: () -> Unit,
    onOpenToolsDrawer: () -> Unit,
    onRewind10: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onForward10: () -> Unit,
    onSeek: (Long) -> Unit,
    onSeekFinished: (Long) -> Unit,
    onSeekingChanged: (Boolean, Long, Float) -> Unit,
    onLockClick: () -> Unit,
    onToggleMute: () -> Unit,
    onRotateClick: () -> Unit,
    onCycleAspect: () -> Unit,
    onCycleSpeed: () -> Unit,
    onToggleAudioOnly: () -> Unit,
    onPipClick: () -> Unit,
    onEpisodesClick: () -> Unit = {},
    onSelectThumbItem: (VishaThumbItem) -> Unit,
    onInteraction: () -> Unit = {}
) {
    val (batteryPct, clockText) = rememberBatteryAndClockState()

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. Top Bar: Down Chevron + Title + CC badge + 3-dot Menu + Battery/Clock
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopStart)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Black.copy(alpha = 0.82f), Color.Transparent)
                    )
                )
                .then(if (isFullscreen) Modifier.statusBarsPadding() else Modifier)
                .padding(horizontal = if (isFullscreen) 14.dp else 6.dp, vertical = if (isFullscreen) 8.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    onInteraction()
                    onBackClick()
                },
                modifier = Modifier
                    .size(44.dp)
                    .testTag("visha_player_back")
            ) {
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = "Collapse Player",
                    tint = Color.White,
                    modifier = Modifier.size(30.dp)
                )
            }

            Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = if (isFullscreen) 15.sp else 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitleInfo.isNullOrBlank()) {
                    Text(
                        text = subtitleInfo,
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (showCastButton) {
                IconButton(
                    onClick = {
                        onInteraction()
                        onCastClick()
                    },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = if (isCastConnected) Icons.Filled.CastConnected else Icons.Filled.Cast,
                        contentDescription = "Cast to TV",
                        tint = if (isCastConnected) Color(0xFF10B981) else Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Crisp Rectangular CC Badge (matching Visha top bar)
            Surface(
                onClick = {
                    onInteraction()
                    onOpenCcDrawer()
                },
                shape = RoundedCornerShape(4.dp),
                color = Color.Transparent,
                border = BorderStroke(1.3.dp, Color.White.copy(alpha = 0.9f)),
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .testTag("visha_player_cc")
            ) {
                Text(
                    text = "CC",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }

            IconButton(
                onClick = {
                    onInteraction()
                    onOpenToolsDrawer()
                },
                modifier = Modifier
                    .size(40.dp)
                    .testTag("visha_player_more")
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = "Player Menu",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }

            if (isFullscreen) {
                Spacer(modifier = Modifier.width(4.dp))
                BatteryAndClockPill(batteryPct = batteryPct, clockText = clockText)
            }
        }

        // 2. Center Controls: -10s | Large Play/Pause | +10s
        if (!isBuffering) {
            Row(
                modifier = Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (isFullscreen) 48.dp else 30.dp)
            ) {
                IconButton(
                    onClick = {
                        onInteraction()
                        onRewind10()
                    },
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.25f))
                        .testTag("visha_rewind_10")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Replay10,
                        contentDescription = "Rewind 10 seconds",
                        tint = Color.White,
                        modifier = Modifier.size(if (isFullscreen) 34.dp else 28.dp)
                    )
                }

                IconButton(
                    onClick = {
                        onInteraction()
                        onTogglePlayPause()
                    },
                    modifier = Modifier
                        .size(if (isFullscreen) 64.dp else 52.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.25f))
                        .testTag("visha_play_pause")
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = Color.White,
                        modifier = Modifier.size(if (isFullscreen) 46.dp else 36.dp)
                    )
                }

                IconButton(
                    onClick = {
                        onInteraction()
                        onForward10()
                    },
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.25f))
                        .testTag("visha_forward_10")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Forward10,
                        contentDescription = "Forward 10 seconds",
                        tint = Color.White,
                        modifier = Modifier.size(if (isFullscreen) 34.dp else 28.dp)
                    )
                }
            }
        } else {
            CircularProgressIndicator(
                color = OneUiBlue,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(48.dp)
            )
        }

        // 3. Bottom Bar: Full-width White Scrub Bar + Utility Icons Left + "For You" Thumbnails Strip Right
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomStart)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                    )
                )
                .then(if (isFullscreen) Modifier.navigationBarsPadding() else Modifier)
                .padding(bottom = if (isFullscreen) 8.dp else 4.dp)
        ) {
            if (isSeeking) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    seekPreviewContent()
                }
            }

            // Full-width crisp white Scrub Bar matching Visha screenshot 3
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (isFullscreen) 18.dp else 10.dp)
            ) {
                VideoProgressBar(
                    currentPositionMs = if (isSeeking) seekPositionMs else currentPositionMs,
                    durationMs = durationMs,
                    onSeek = {
                        onInteraction()
                        onSeek(it)
                    },
                    onSeekFinished = {
                        onInteraction()
                        onSeekFinished(it)
                    },
                    onSeekingChanged = { seeking, ms, frac ->
                        onInteraction()
                        onSeekingChanged(seeking, ms, frac)
                    },
                    activeColor = Color.White,
                    inactiveColor = Color.White.copy(alpha = 0.36f),
                    thumbColor = Color.White,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatVishaHms(if (isSeeking) seekPositionMs else currentPositionMs),
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = formatVishaHms(durationMs),
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Spacer(modifier = Modifier.height(if (isFullscreen) 6.dp else 2.dp))

            // Utility Icons + "For You" Horizontal Thumbnails Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (isFullscreen) 14.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left utility icons cluster
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isFullscreen) 2.dp else 0.dp)
                ) {
                    IconButton(
                        onClick = {
                            onInteraction()
                            onLockClick()
                        },
                        modifier = Modifier
                            .size(if (isFullscreen) 40.dp else 34.dp)
                            .testTag("visha_lock")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = "Lock Controls",
                            tint = Color.White,
                            modifier = Modifier.size(if (isFullscreen) 21.dp else 18.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            onInteraction()
                            onToggleMute()
                        },
                        modifier = Modifier.size(if (isFullscreen) 40.dp else 34.dp)
                    ) {
                        Icon(
                            imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = if (isMuted) "Unmute" else "Mute",
                            tint = if (isMuted) OneUiBlue else Color.White,
                            modifier = Modifier.size(if (isFullscreen) 21.dp else 18.dp)
                        )
                    }

                    if (showRotateButton) {
                        IconButton(
                            onClick = {
                                onInteraction()
                                onRotateClick()
                            },
                            modifier = Modifier
                                .size(if (isFullscreen) 40.dp else 34.dp)
                                .testTag("visha_rotate_fullscreen")
                        ) {
                            Icon(
                                imageVector = if (isFullscreen) Icons.Filled.ScreenRotation else Icons.Filled.Fullscreen,
                                contentDescription = if (isFullscreen) "Rotate Screen" else "Expand Fullscreen",
                                tint = Color.White,
                                modifier = Modifier.size(if (isFullscreen) 20.dp else 20.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            onInteraction()
                            onCycleAspect()
                        },
                        modifier = Modifier.size(if (isFullscreen) 40.dp else 34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AspectRatio,
                            contentDescription = "Aspect: $resizeLabel",
                            tint = Color.White,
                            modifier = Modifier.size(if (isFullscreen) 20.dp else 18.dp)
                        )
                    }

                    if (isFullscreen) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    onInteraction()
                                    onCycleSpeed()
                                }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (currentSpeed == 1.0f) {
                                Icon(
                                    imageVector = Icons.Outlined.PlayCircle,
                                    contentDescription = "Playback Speed",
                                    tint = Color.White,
                                    modifier = Modifier.size(21.dp)
                                )
                            } else {
                                Text(
                                    text = "${currentSpeed}x",
                                    color = OneUiBlue,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                onInteraction()
                                onToggleAudioOnly()
                            },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Headset,
                                contentDescription = "Audio Only Mode",
                                tint = if (isAudioOnly) OneUiBlue else Color.White,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            onInteraction()
                            onPipClick()
                        },
                        modifier = Modifier.size(if (isFullscreen) 40.dp else 34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PictureInPictureAlt,
                            contentDescription = "Picture in Picture",
                            tint = Color.White,
                            modifier = Modifier.size(if (isFullscreen) 20.dp else 18.dp)
                        )
                    }

                    if (showEpisodesButton && isFullscreen) {
                        IconButton(
                            onClick = {
                                onInteraction()
                                onEpisodesClick()
                            },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.PlaylistPlay,
                                contentDescription = "Episodes",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                // Right Side: For You Thumbnails Strip (visible in fullscreen just like Screenshots 3 & 5)
                if (isFullscreen && forYouThumbs.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    LazyRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        contentPadding = PaddingValues(end = 4.dp)
                    ) {
                        items(forYouThumbs, key = { it.id }) { thumb ->
                            Box(
                                modifier = Modifier
                                    .size(width = 86.dp, height = 48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF181B22))
                                    .border(
                                        width = if (thumb.isSelected) 2.dp else 1.dp,
                                        color = if (thumb.isSelected) Color.White else Color.White.copy(alpha = 0.22f),
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        onInteraction()
                                        onSelectThumbItem(thumb)
                                    }
                            ) {
                                AsyncImage(
                                    model = thumb.thumbnailModel,
                                    contentDescription = thumb.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .align(Alignment.BottomCenter)
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))
                                            )
                                        )
                                        .padding(horizontal = 5.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = thumb.title,
                                        color = Color.White,
                                        fontSize = 8.5.sp,
                                        fontWeight = if (thumb.isSelected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BatteryAndClockPill(batteryPct: Int, clockText: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Compact outline battery with live percentage fill bar
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(modifier = Modifier.size(width = 22.dp, height = 11.dp)) {
                val bodyW = size.width - 2.dp.toPx()
                val bodyH = size.height
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.85f),
                    topLeft = Offset.Zero,
                    size = Size(bodyW, bodyH),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.2.dp.toPx())
                )
                val fillW = ((bodyW - 3.dp.toPx()) * (batteryPct / 100f)).coerceAtLeast(1.5.dp.toPx())
                drawRoundRect(
                    color = if (batteryPct <= 15) Color(0xFFEF4444) else Color.White,
                    topLeft = Offset(1.5.dp.toPx(), 1.5.dp.toPx()),
                    size = Size(fillW, bodyH - 3.dp.toPx()),
                    cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
                )
                drawRect(
                    color = Color.White.copy(alpha = 0.85f),
                    topLeft = Offset(bodyW, bodyH * 0.28f),
                    size = Size(2.dp.toPx(), bodyH * 0.44f)
                )
            }
        }
        Text(
            text = clockText,
            color = Color.White.copy(alpha = 0.92f),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

/**
 * Right-hand translucent glass Tools Drawer (Timer + Loop Mode + 2x4 Grid) matching Screenshot 1.
 */
@Composable
fun VishaToolsSideDrawer(
    visible: Boolean,
    isFullscreen: Boolean,
    sleepTimerMinutes: Int,
    sleepRemainingMs: Long,
    loopMode: VishaLoopMode,
    isEqActive: Boolean,
    isFavourite: Boolean,
    showDeleteAction: Boolean,
    onSelectTimerMinutes: (Int) -> Unit,
    onSelectLoopMode: (VishaLoopMode) -> Unit,
    onAudioTrackClick: () -> Unit,
    onEqualizerClick: () -> Unit,
    onFavouriteClick: () -> Unit,
    onShareClick: () -> Unit,
    onInfoClick: () -> Unit,
    onGestureClick: () -> Unit,
    onSecondaryActionClick: () -> Unit, // Quality / Feedback / Download
    secondaryActionLabel: String,
    secondaryActionIcon: ImageVector,
    onDeleteOrDismissClick: () -> Unit,
    onDismiss: () -> Unit
) {
    var showCustomTimerDialog by remember { mutableStateOf(false) }
    var customMinutesText by remember { mutableStateOf("20") }

    if (showCustomTimerDialog) {
        AlertDialog(
            onDismissRequest = { showCustomTimerDialog = false },
            containerColor = Color(0xFF1A1E28),
            title = { Text("Custom Sleep Timer", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = customMinutesText,
                    onValueChange = { customMinutesText = it.filter { ch -> ch.isDigit() }.take(3) },
                    label = { Text("Minutes") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val mins = customMinutesText.toIntOrNull()?.coerceIn(1, 360) ?: 15
                        onSelectTimerMinutes(mins)
                        showCustomTimerDialog = false
                    }
                ) { Text("Start") }
            },
            dismissButton = {
                TextButton(onClick = { showCustomTimerDialog = false }) { Text("Cancel") }
            }
        )
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismiss() }
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = slideInHorizontally(initialOffsetX = { it }),
                exit = slideOutHorizontally(targetOffsetX = { it }),
                modifier = Modifier.align(Alignment.CenterEnd)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(if (isFullscreen) 0.52f else 0.85f)
                        .background(Color(0xDE0B0E14))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                        .then(if (isFullscreen) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier.statusBarsPadding())
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    // Section 1: Sleep Timer
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Timer",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (sleepRemainingMs > 0L) {
                                Text(
                                    text = "${formatVishaHms(sleepRemainingMs)} left",
                                    color = OneUiBlue,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White.copy(alpha = 0.08f)
                        ) {
                            val presets = listOf(0 to "Off", 15 to "15", 30 to "30", 45 to "45", 60 to "60", -1 to "Custom")
                            val isCustomActive = sleepTimerMinutes > 0 && sleepTimerMinutes !in setOf(15, 30, 45, 60)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                presets.forEach { (mins, label) ->
                                    val selected = when (mins) {
                                        -1 -> isCustomActive
                                        else -> sleepTimerMinutes == mins
                                    }
                                    Surface(
                                        onClick = {
                                            if (mins == -1) {
                                                showCustomTimerDialog = true
                                            } else {
                                                onSelectTimerMinutes(mins)
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) Color.White else Color.Transparent,
                                        modifier = Modifier.testTag("visha_timer_$label")
                                    ) {
                                        Text(
                                            text = if (mins == -1 && isCustomActive) "${sleepTimerMinutes}m" else label,
                                            color = if (selected) Color.Black else Color.White.copy(alpha = 0.8f),
                                            fontSize = 12.5.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Section 2: Loop Mode Segmented Pill
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = loopMode.label,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White.copy(alpha = 0.08f)
                        ) {
                            val itemsList = listOf(
                                VishaLoopMode.REPEAT_ALL to Icons.Filled.Repeat,
                                VishaLoopMode.PLAY_ONCE to Icons.Outlined.PlayArrow,
                                VishaLoopMode.REPEAT_ONE to Icons.Filled.RepeatOne,
                                VishaLoopMode.SHUFFLE to Icons.Filled.Shuffle
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                itemsList.forEach { (mode, icon) ->
                                    val selected = loopMode == mode
                                    Surface(
                                        onClick = { onSelectLoopMode(mode) },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) Color.White else Color.Transparent,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(40.dp)
                                            .testTag("visha_loop_${mode.name}")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = icon,
                                                contentDescription = mode.label,
                                                tint = if (selected) Color.Black else Color.White.copy(alpha = 0.85f),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Section 3: 2x4 Grid Quick Tools matching Screenshot 1
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            VishaGridToolButton(
                                icon = Icons.Outlined.Mic,
                                label = "Audio Track",
                                onClick = onAudioTrackClick,
                                modifier = Modifier.weight(1f)
                            )
                            VishaGridToolButton(
                                icon = Icons.Filled.Tune,
                                label = "Equaliser",
                                tint = if (isEqActive) OneUiBlue else Color.White,
                                onClick = onEqualizerClick,
                                modifier = Modifier.weight(1f)
                            )
                            VishaGridToolButton(
                                icon = if (isFavourite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                label = "Favourite",
                                tint = if (isFavourite) Color(0xFFFF4081) else Color.White,
                                onClick = onFavouriteClick,
                                modifier = Modifier.weight(1f)
                            )
                            VishaGridToolButton(
                                icon = Icons.Outlined.Share,
                                label = "Share",
                                onClick = onShareClick,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(modifier = Modifier.fillMaxWidth()) {
                            VishaGridToolButton(
                                icon = Icons.Outlined.Info,
                                label = "Info",
                                onClick = onInfoClick,
                                modifier = Modifier.weight(1f)
                            )
                            VishaGridToolButton(
                                icon = Icons.Outlined.TouchApp,
                                label = "Gesture",
                                onClick = onGestureClick,
                                modifier = Modifier.weight(1f)
                            )
                            VishaGridToolButton(
                                icon = secondaryActionIcon,
                                label = secondaryActionLabel,
                                onClick = onSecondaryActionClick,
                                modifier = Modifier.weight(1f)
                            )
                            VishaGridToolButton(
                                icon = if (showDeleteAction) Icons.Outlined.Delete else Icons.Outlined.Feedback,
                                label = if (showDeleteAction) "Delete" else "Feedback",
                                tint = if (showDeleteAction) Color(0xFFEF4444) else Color.White,
                                onClick = onDeleteOrDismissClick,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VishaGridToolButton(
    icon: ImageVector,
    label: String,
    tint: Color = Color.White,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            color = if (tint == OneUiBlue) OneUiBlue else Color.White.copy(alpha = 0.88f),
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Right-hand translucent glass Subtitle Drawer (`CC`) matching Screenshot 2, with live Select Subtitle & Download Subtitles views.
 */
@Composable
fun VishaSubtitleSideDrawer(
    visible: Boolean,
    isFullscreen: Boolean,
    subtitleOptions: List<VishaSubtitleOption>,
    isDownloadingSubtitles: Boolean,
    statusMessage: String?,
    onSelectSubtitleOption: (VishaSubtitleOption?) -> Unit,
    onDownloadLanguageCode: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var subPage by remember(visible) { mutableStateOf("MENU") } // MENU | SELECT | DOWNLOAD

    val deviceLangCode = remember {
        Locale.getDefault().language.lowercase().takeIf { it.length in 2..3 && it != "und" } ?: "en"
    }
    val deviceLangName = remember(deviceLangCode) {
        Locale(deviceLangCode).getDisplayLanguage(Locale.ENGLISH).ifBlank { deviceLangCode.uppercase() }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismiss() }
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = slideInHorizontally(initialOffsetX = { it }),
                exit = slideOutHorizontally(targetOffsetX = { it }),
                modifier = Modifier.align(Alignment.CenterEnd)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(if (isFullscreen) 0.50f else 0.84f)
                        .background(Color(0xDE0B0E14))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                        .then(if (isFullscreen) Modifier.statusBarsPadding().navigationBarsPadding() else Modifier.statusBarsPadding())
                        .padding(horizontal = 22.dp, vertical = 22.dp)
                ) {
                    when (subPage) {
                        "MENU" -> {
                            Text(
                                text = "Subtitle",
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(22.dp))

                            val activeLabel = subtitleOptions.firstOrNull { it.isSelected }?.label ?: "Off"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { subPage = "SELECT" }
                                    .padding(vertical = 14.dp)
                                    .testTag("visha_select_subtitle_row"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = "Select Subtitle",
                                        color = Color.White,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = activeLabel,
                                        color = OneUiBlue,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Filled.ChevronRight,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.7f)
                                )
                            }

                            HorizontalDivider(color = Color.White.copy(alpha = 0.14f))

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { subPage = "DOWNLOAD" }
                                    .padding(vertical = 14.dp)
                                    .testTag("visha_download_subtitle_row"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text(
                                        text = "Download Subtitles",
                                        color = Color.White,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "English & $deviceLangName (auto-cached)",
                                        color = Color.White.copy(alpha = 0.6f),
                                        fontSize = 11.5.sp
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Filled.ChevronRight,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.7f)
                                )
                            }
                        }

                        "SELECT" -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                IconButton(onClick = { subPage = "MENU" }) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                                }
                                Text(
                                    text = "Select Subtitle",
                                    color = Color.White,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
                            Spacer(modifier = Modifier.height(8.dp))

                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                val noneSelected = subtitleOptions.none { it.isSelected }
                                item {
                                    Surface(
                                        onClick = {
                                            onSelectSubtitleOption(null)
                                            onDismiss()
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (noneSelected) OneUiBlue.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("Off (Disabled)", color = Color.White, fontWeight = FontWeight.Medium)
                                            if (noneSelected) {
                                                Icon(Icons.Filled.Check, contentDescription = null, tint = OneUiBlue)
                                            }
                                        }
                                    }
                                }
                                items(subtitleOptions, key = { it.id }) { opt ->
                                    Surface(
                                        onClick = {
                                            onSelectSubtitleOption(opt)
                                            onDismiss()
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (opt.isSelected) OneUiBlue.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = opt.label,
                                                    color = Color.White,
                                                    fontWeight = if (opt.isSelected) FontWeight.Bold else FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (!opt.badge.isNullOrBlank()) {
                                                    Text(opt.badge, color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
                                                }
                                            }
                                            if (opt.isSelected) {
                                                Icon(Icons.Filled.Check, contentDescription = null, tint = OneUiBlue)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        "DOWNLOAD" -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                IconButton(onClick = { subPage = "MENU" }) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                                }
                                Text(
                                    text = "Download Subtitles",
                                    color = Color.White,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
                            Spacer(modifier = Modifier.height(10.dp))

                            if (isDownloadingSubtitles) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(vertical = 8.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = OneUiBlue)
                                    Text("Fetching subtitle from OpenSubtitles...", color = Color.White, fontSize = 13.sp)
                                }
                            } else if (!statusMessage.isNullOrBlank()) {
                                Text(
                                    text = statusMessage,
                                    color = OneUiBlue,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(bottom = 8.dp)
                                )
                            }

                            val langs = remember(deviceLangCode, deviceLangName) {
                                buildList {
                                    add("en" to "English")
                                    if (deviceLangCode != "en") add(deviceLangCode to "$deviceLangName (Device)")
                                    add("es" to "Español")
                                    add("fr" to "Français")
                                    add("pt" to "Português")
                                    add("hi" to "Hindi")
                                    add("ar" to "Arabic")
                                    add("de" to "Deutsch")
                                }.distinctBy { it.first }
                            }

                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                items(langs, key = { it.first }) { (code, name) ->
                                    Surface(
                                        onClick = { onDownloadLanguageCode(code) },
                                        shape = RoundedCornerShape(12.dp),
                                        color = Color.White.copy(alpha = 0.08f)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                            Icon(
                                                imageVector = Icons.Filled.Download,
                                                contentDescription = "Download $name",
                                                tint = OneUiBlue,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
