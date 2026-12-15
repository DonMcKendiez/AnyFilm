package com.example.ui.screens.downloader

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.tools.ExtractedMediaFormat
import com.example.tools.ExtractedMediaInfo
import com.example.tools.YtDlpEngine
import com.example.tools.YtPlaylistInfo

@Composable
fun FormatPickerDialog(
    info: ExtractedMediaInfo,
    useAria2c: Boolean,
    onToggleAria2c: (Boolean) -> Unit,
    onSelectFormat: (ExtractedMediaFormat) -> Unit,
    onDismiss: () -> Unit
) {
    val videoFormats = remember(info) { info.formats.filter { !it.isAudioOnly } }
    val audioFormats = remember(info) { info.formats.filter { it.isAudioOnly } }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (info.thumbnailUrl.isNotBlank()) {
                    AsyncImage(
                        model = info.thumbnailUrl,
                        contentDescription = info.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = info.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = buildString {
                                append(info.platform)
                                if (info.author.isNotBlank()) append(" • ${info.author}")
                                if (info.durationSec > 0) append(" • ${YtDlpEngine.formatDuration(info.durationSec)}")
                            },
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (!info.note.isNullOrBlank()) {
                        Text(
                            text = info.note,
                            fontSize = 11.sp,
                            color = Color(0xFF1DB954),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 390.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (YtDlpEngine.isAria2cReady) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onToggleAria2c(!useAria2c) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Filled.Bolt,
                                    contentDescription = "Turbo Mode",
                                    tint = Color(0xFF28B8E8),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Aria2c Multi-Thread Turbo", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                    Text("8x parallel connections for fast HD video", fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(
                                    checked = useAria2c,
                                    onCheckedChange = onToggleAria2c
                                )
                            }
                        }
                    }
                }

                if (videoFormats.isNotEmpty()) {
                    item {
                        Text(
                            text = "VIDEO • FFMPEG MUXED MP4",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            letterSpacing = 0.8.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    items(videoFormats, key = { it.id }) { fmt ->
                        Button(
                            onClick = { onSelectFormat(fmt) },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Movie, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (fmt.sizeLabel.isNotBlank()) "${fmt.label} • ${fmt.sizeLabel}" else fmt.label,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (audioFormats.isNotEmpty()) {
                    item {
                        Text(
                            text = "MUSIC & AUDIO • SAVES TO DMXPLAY/MUSIC",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF28B8E8),
                            letterSpacing = 0.8.sp,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    items(audioFormats, key = { it.id }) { fmt ->
                        OutlinedButton(
                            onClick = { onSelectFormat(fmt) },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, Color(0xFF28B8E8).copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                Icons.Filled.MusicNote,
                                contentDescription = null,
                                tint = Color(0xFF28B8E8),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (fmt.sizeLabel.isNotBlank()) "${fmt.label} • ${fmt.sizeLabel}" else fmt.label,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun PlaylistBatchDialog(
    playlist: YtPlaylistInfo,
    useAria2c: Boolean,
    onToggleAria2c: (Boolean) -> Unit,
    onEnqueueBatch: (selectedIndices: List<Int>, asAudio: Boolean, qualityHeight: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val selectedIds = remember(playlist) {
        mutableStateMapOf<Int, Boolean>().apply {
            playlist.entries.indices.forEach { put(it, true) }
        }
    }
    val selectedCount = selectedIds.values.count { it }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = playlist.title,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${playlist.author} • ${playlist.entries.size} items",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$selectedCount of ${playlist.entries.size} selected",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    TextButton(
                        onClick = {
                            val nextVal = selectedCount < playlist.entries.size
                            playlist.entries.indices.forEach { selectedIds[it] = nextVal }
                        }
                    ) {
                        Text(if (selectedCount < playlist.entries.size) "Select All" else "Clear All")
                    }
                }

                LazyColumn(
                    modifier = Modifier.heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(playlist.entries.size) { idx ->
                        val item = playlist.entries[idx]
                        val checked = selectedIds[idx] == true
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedIds[idx] = !checked }
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { selectedIds[idx] = it }
                                )
                                if (item.thumbnailUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = item.thumbnailUrl,
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(width = 64.dp, height = 40.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val dur = YtDlpEngine.formatDuration(item.durationSec)
                                    Text(
                                        text = if (dur.isNotBlank()) "${item.author} • $dur" else item.author,
                                        fontSize = 10.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                if (YtDlpEngine.isAria2cReady) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Aria2c Turbo Acceleration", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Switch(checked = useAria2c, onCheckedChange = onToggleAria2c)
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = selectedCount > 0,
                        onClick = {
                            val chosen = selectedIds.entries.filter { it.value }.map { it.key }.sorted()
                            onEnqueueBatch(chosen, true, 0)
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0381FE)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.MusicNote, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Download $selectedCount as MP3 (320kbps)", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        enabled = selectedCount > 0,
                        onClick = {
                            val chosen = selectedIds.entries.filter { it.value }.map { it.key }.sorted()
                            onEnqueueBatch(chosen, false, 1080)
                        },
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Movie, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Download $selectedCount as 1080p MP4", fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun UpstreamForkInfoDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Code, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Downloader Engine Info", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Powered by JunkFood02/youtubedl-android (v0.18.1) with bundled yt-dlp, FFmpeg stream muxing/MP3 conversion, and Aria2c multi-thread acceleration.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("Capabilities", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                        Text("• 1,000+ platforms (YouTube, Shorts, YT Music, IG, TikTok, FB)", fontSize = 11.5.sp)
                        Text("• Direct YouTube search & playlist batch downloads", fontSize = 11.5.sp)
                        Text("• 1080p/4K adaptive video+audio FFmpeg merging & MP3 320k", fontSize = 11.5.sp)
                        Text("• WebView session cookie bridging for signed-in streams", fontSize = 11.5.sp)
                    }
                }
                Text(
                    text = "Want your own GitHub fork? Tap below to open the upstream repository on GitHub and click Fork.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                shape = CircleShape,
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://github.com/JunkFood02/youtubedl-android")
                            )
                        )
                    }
                }
            ) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Open GitHub Repo", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
