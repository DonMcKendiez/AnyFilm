package com.example.lyrics

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.data.preferences.PreferencesManager
import com.example.ui.components.DmxEmptyState
import com.example.ui.components.DmxWaveformLoader
import com.example.ui.theme.OneUiCyanAccent
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun SyncedLyricsView(
    lyricsState: LyricsUiState,
    currentPositionMs: Long,
    animationStyle: String,
    onSeekTo: (Long) -> Unit,
    onRefreshOnline: () -> Unit,
    onGenerateWithAi: () -> Unit,
    onSaveEditedLines: (List<LyricLine>) -> Unit,
    modifier: Modifier = Modifier
) {
    var showLrcEditor by remember { mutableStateOf(false) }
    val currentSuccess = (lyricsState as? LyricsUiState.Success)?.result

    if (showLrcEditor) {
        LrcEditorDialog(
            initialLines = currentSuccess?.lines.orEmpty(),
            currentPositionMs = currentPositionMs,
            onDismiss = { showLrcEditor = false },
            onSave = { updated ->
                onSaveEditedLines(updated)
                showLrcEditor = false
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        // Lyrics source pill header & actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                color = Color.White.copy(alpha = 0.14f),
                shape = CircleShape
            ) {
                Text(
                    text = when (lyricsState) {
                        is LyricsUiState.Success -> "${lyricsState.result.source} • ${styleDisplayName(animationStyle)}"
                        is LyricsUiState.Loading -> lyricsState.stepMessage
                        else -> styleDisplayName(animationStyle)
                    },
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilledTonalIconButton(
                    onClick = onRefreshOnline,
                    modifier = Modifier.size(36.dp),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = Color.White.copy(alpha = 0.14f),
                        contentColor = Color.White
                    )
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh Lyrics", modifier = Modifier.size(18.dp))
                }
                FilledTonalIconButton(
                    onClick = onGenerateWithAi,
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("ai_generate_lyrics_button"),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                        contentColor = Color.White
                    )
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = "Generate AI Synced Lyrics", modifier = Modifier.size(18.dp))
                }
                FilledTonalIconButton(
                    onClick = { showLrcEditor = true },
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("edit_lrc_button"),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = Color.White.copy(alpha = 0.14f),
                        contentColor = Color.White
                    )
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = "LRC Editor", modifier = Modifier.size(18.dp))
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            when (lyricsState) {
                is LyricsUiState.Idle,
                is LyricsUiState.Loading -> {
                    DmxWaveformLoader(
                        caption = (lyricsState as? LyricsUiState.Loading)?.stepMessage ?: "Syncing lyrics...",
                        ringSize = 84.dp
                    )
                }

                is LyricsUiState.Empty -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        DmxEmptyState(
                            title = "No Synced Lyrics Found",
                            subtitle = lyricsState.message,
                            useMutedFace = false
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onGenerateWithAi,
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                            ) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Generate AI Lyrics", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { showLrcEditor = true },
                                shape = CircleShape,
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.4f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                            ) {
                                Text("LRC Editor", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                is LyricsUiState.Error -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(20.dp)
                    ) {
                        Text(
                            text = "Lyrics Lookup Error",
                            color = Color(0xFFFF6E75),
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = lyricsState.message,
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = onRefreshOnline, shape = CircleShape) {
                                Text("Retry Online")
                            }
                            OutlinedButton(
                                onClick = { showLrcEditor = true },
                                shape = CircleShape,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                            ) {
                                Text("Manual LRC")
                            }
                        }
                    }
                }

                is LyricsUiState.Success -> {
                    val lines = lyricsState.result.lines
                    val activeIndex = remember(lines, currentPositionMs) {
                        LrcParser.findActiveLineIndex(lines, currentPositionMs)
                    }

                    if (animationStyle == PreferencesManager.LYRICS_KINETIC_SLIDE) {
                        KineticSlideLyricsCanvas(
                            lines = lines,
                            activeIndex = activeIndex,
                            onSeekTo = onSeekTo
                        )
                    } else {
                        SpotifyScrollLyricsList(
                            lines = lines,
                            activeIndex = activeIndex,
                            currentPositionMs = currentPositionMs,
                            animationStyle = animationStyle,
                            onSeekTo = onSeekTo
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SpotifyScrollLyricsList(
    lines: List<LyricLine>,
    activeIndex: Int,
    currentPositionMs: Long,
    animationStyle: String,
    onSeekTo: (Long) -> Unit
) {
    val listState = rememberLazyListState()

    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0 && activeIndex < lines.size) {
            val targetIdx = (activeIndex - 2).coerceAtLeast(0)
            listState.animateScrollToItem(targetIdx)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 36.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        itemsIndexed(lines) { index, line ->
            val isActive = index == activeIndex
            val nextTimestamp = lines.getOrNull(index + 1)?.timestampMs ?: (line.timestampMs + 4000L)
            val lineDuration = (nextTimestamp - line.timestampMs).coerceAtLeast(500L)
            val lineProgress = if (isActive) {
                ((currentPositionMs - line.timestampMs).toFloat() / lineDuration.toFloat()).coerceIn(0f, 1f)
            } else if (index < activeIndex) 1f else 0f

            val scale by animateFloatAsState(
                targetValue = when {
                    isActive && animationStyle == PreferencesManager.LYRICS_WAVEFORM_PULSE -> 1.1f
                    isActive -> 1.07f
                    else -> 0.96f
                },
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "lyric_scale"
            )
            val alpha by animateFloatAsState(
                targetValue = when {
                    isActive -> 1f
                    index < activeIndex -> 0.45f
                    else -> 0.36f
                },
                animationSpec = tween(260),
                label = "lyric_alpha"
            )
            val textColor by animateColorAsState(
                targetValue = if (isActive) Color.White else Color.White.copy(alpha = 0.72f),
                animationSpec = tween(250),
                label = "lyric_color"
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onSeekTo(line.timestampMs) }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .scale(scale)
                    .alpha(alpha),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isActive && animationStyle == PreferencesManager.LYRICS_WAVEFORM_PULSE) {
                    MiniCoralWaveIndicator(modifier = Modifier.padding(end = 10.dp))
                }

                when {
                    isActive && animationStyle == PreferencesManager.LYRICS_KARAOKE_SWEEP -> {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            // Unswept dim layer
                            Text(
                                text = line.text,
                                color = Color.White.copy(alpha = 0.35f),
                                fontSize = 24.sp,
                                lineHeight = 31.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            // Swept highlight layer clipped left-to-right by song progress
                            Text(
                                text = line.text,
                                color = OneUiCyanAccent,
                                fontSize = 24.sp,
                                lineHeight = 31.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.drawWithContent {
                                    clipRect(right = size.width * lineProgress) {
                                        this@drawWithContent.drawContent()
                                    }
                                }
                            )
                        }
                    }

                    else -> {
                        Text(
                            text = line.text,
                            color = textColor,
                            fontSize = if (isActive) 24.sp else 19.sp,
                            lineHeight = if (isActive) 31.sp else 26.sp,
                            fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.SemiBold,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KineticSlideLyricsCanvas(
    lines: List<LyricLine>,
    activeIndex: Int,
    onSeekTo: (Long) -> Unit
) {
    val safeIndex = activeIndex.coerceIn(0, (lines.size - 1).coerceAtLeast(0))
    val currentLine = lines.getOrNull(safeIndex)
    val prevLine = lines.getOrNull(safeIndex - 1)
    val nextLine = lines.getOrNull(safeIndex + 1)
    val afterNext = lines.getOrNull(safeIndex + 2)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.Start
    ) {
        if (prevLine != null) {
            Text(
                text = prevLine.text,
                color = Color.White.copy(alpha = 0.35f),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSeekTo(prevLine.timestampMs) }
                    .padding(vertical = 4.dp)
            )
            Spacer(modifier = Modifier.height(14.dp))
        }

        AnimatedContent(
            targetState = currentLine,
            transitionSpec = {
                (slideInVertically { it / 2 } + fadeIn(tween(260))) togetherWith
                    (slideOutVertically { -it / 2 } + fadeOut(tween(220)))
            },
            label = "kinetic_slide_line"
        ) { active ->
            Text(
                text = active?.text ?: "Instrumental...",
                color = Color.White,
                fontSize = 28.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (nextLine != null) {
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = nextLine.text,
                color = OneUiCyanAccent.copy(alpha = 0.72f),
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSeekTo(nextLine.timestampMs) }
                    .padding(vertical = 4.dp)
            )
        }

        if (afterNext != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = afterNext.text,
                color = Color.White.copy(alpha = 0.32f),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSeekTo(afterNext.timestampMs) }
                    .padding(vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun MiniCoralWaveIndicator(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "mini_coral_wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(800, easing = LinearEasing), RepeatMode.Restart),
        label = "phase"
    )
    Canvas(modifier = modifier.size(width = 22.dp, height = 22.dp)) {
        val barWidth = 3.dp.toPx()
        val gap = 2.dp.toPx()
        val centerY = size.height / 2f
        for (i in 0 until 4) {
            val h = 6.dp.toPx() + 12.dp.toPx() * (0.5f + 0.5f * sin(phase + i * 0.9f))
            drawRoundRect(
                color = Color(0xFFFF454F),
                topLeft = Offset(i * (barWidth + gap), centerY - h / 2f),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
fun LrcEditorDialog(
    initialLines: List<LyricLine>,
    currentPositionMs: Long,
    onDismiss: () -> Unit,
    onSave: (List<LyricLine>) -> Unit
) {
    val context = LocalContext.current
    var editableLines by remember(initialLines) {
        mutableStateOf(
            if (initialLines.isNotEmpty()) initialLines
            else listOf(LyricLine(0L, "Tap Stamp to sync line to playback"))
        )
    }
    var newLineText by remember { mutableStateOf("") }
    var isDictating by remember { mutableStateOf(false) }

    val speechRecognizer = remember(context) {
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context)
        } else null
    }

    DisposableEffect(speechRecognizer) {
        onDispose {
            runCatching { speechRecognizer?.destroy() }
        }
    }

    val startDictation = {
        val recognizer = speechRecognizer
        if (recognizer != null) {
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { isDictating = true }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { isDictating = false }
                override fun onError(error: Int) { isDictating = false }
                override fun onResults(results: Bundle?) {
                    isDictating = false
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val heard = matches?.firstOrNull()?.trim().orEmpty()
                    if (heard.isNotBlank()) {
                        editableLines = (editableLines + LyricLine(currentPositionMs, heard))
                            .sortedBy { it.timestampMs }
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            }
            recognizer.startListening(intent)
        }
    }

    val audioPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startDictation()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Synced LRC Editor",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onDismiss, shape = CircleShape) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = { onSave(editableLines) },
                            shape = CircleShape
                        ) {
                            Text("Save LRC", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Quick Add + Live Speech-to-LRC bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newLineText,
                        onValueChange = { newLineText = it },
                        placeholder = { Text("Type lyric line...") },
                        singleLine = true,
                        shape = CircleShape,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (newLineText.isNotBlank()) {
                                editableLines = (editableLines + LyricLine(currentPositionMs, newLineText.trim()))
                                    .sortedBy { it.timestampMs }
                                newLineText = ""
                            }
                        },
                        shape = CircleShape
                    ) {
                        Icon(Icons.Filled.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Stamp")
                    }
                    if (speechRecognizer != null) {
                        FilledTonalIconButton(
                            onClick = {
                                if (isDictating) {
                                    speechRecognizer.stopListening()
                                    isDictating = false
                                } else {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) startDictation()
                                    else audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = if (isDictating) Icons.Filled.Stop else Icons.Filled.Mic,
                                contentDescription = "Voice Dictate LRC",
                                tint = if (isDictating) Color(0xFFFF454F) else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(editableLines) { idx, line ->
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AssistChip(
                                    onClick = {
                                        val copy = editableLines.toMutableList()
                                        copy[idx] = line.copy(timestampMs = currentPositionMs)
                                        editableLines = copy.sortedBy { it.timestampMs }
                                    },
                                    label = {
                                        Text(
                                            text = LrcParser.formatTimestampTag(line.timestampMs),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    },
                                    shape = CircleShape
                                )
                                Text(
                                    text = line.text,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 14.sp,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

fun styleDisplayName(styleId: String): String = when (styleId) {
    PreferencesManager.LYRICS_KARAOKE_SWEEP -> "Karaoke Word Sweep"
    PreferencesManager.LYRICS_WAVEFORM_PULSE -> "Waveform Bounce"
    PreferencesManager.LYRICS_KINETIC_SLIDE -> "Kinetic Slide"
    else -> "Spotify Smooth Focus"
}
