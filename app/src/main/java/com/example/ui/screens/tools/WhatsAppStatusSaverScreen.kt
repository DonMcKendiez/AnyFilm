package com.example.ui.screens.tools

import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.documentfile.provider.DocumentFile
import coil.compose.AsyncImage
import com.example.data.preferences.PreferencesManager
import com.example.ui.components.DmxEmptyState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class StatusMediaItem(
    val uri: Uri,
    val name: String,
    val isVideo: Boolean
)

@Composable
fun WhatsAppStatusSaverScreen(
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { PreferencesManager(context) }

    var savedTreeUri by remember { mutableStateOf(prefs.whatsappStatusTreeUri) }
    var statusItems by remember { mutableStateOf<List<StatusMediaItem>>(emptyList()) }
    var showVideosTab by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }

    suspend fun loadStatusesFromTree(treeUriStr: String) {
        if (treeUriStr.isBlank()) return
        isLoading = true
        statusItems = withContext(Dispatchers.IO) {
            runCatching {
                val root = DocumentFile.fromTreeUri(context, Uri.parse(treeUriStr))
                root?.listFiles()
                    ?.filter { f ->
                        val n = f.name.orEmpty().lowercase()
                        f.isFile && (n.endsWith(".jpg") || n.endsWith(".png") || n.endsWith(".webp") || n.endsWith(".mp4"))
                    }
                    ?.sortedByDescending { it.lastModified() }
                    ?.map { f ->
                        val name = f.name.orEmpty()
                        StatusMediaItem(
                            uri = f.uri,
                            name = name,
                            isVideo = name.endsWith(".mp4", ignoreCase = true)
                        )
                    }.orEmpty()
            }.getOrDefault(emptyList())
        }
        isLoading = false
    }

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val uriStr = uri.toString()
            prefs.whatsappStatusTreeUri = uriStr
            savedTreeUri = uriStr
            scope.launch { loadStatusesFromTree(uriStr) }
        }
    }

    LaunchedEffect(savedTreeUri) {
        if (savedTreeUri.isNotBlank()) {
            loadStatusesFromTree(savedTreeUri)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column {
                    Text("WhatsApp Status Saver", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text("Save photo & video statuses offline", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            OutlinedButton(
                onClick = {
                    val hint = Uri.parse("content://com.android.externalstorage.documents/document/primary%3AAndroid%2Fmedia%2Fcom.whatsapp%2FWhatsApp%2FMedia%2F.Statuses")
                    folderPicker.launch(hint)
                },
                shape = CircleShape
            ) {
                Text("Folder", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Images / Videos Pill Tabs
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilterChip(
                selected = !showVideosTab,
                onClick = { showVideosTab = false },
                label = { Text("Images (${statusItems.count { !it.isVideo }})") },
                shape = CircleShape,
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = Color.White
                ),
                border = null
            )
            FilterChip(
                selected = showVideosTab,
                onClick = { showVideosTab = true },
                label = { Text("Videos (${statusItems.count { it.isVideo }})") },
                shape = CircleShape,
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = Color.White
                ),
                border = null
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        val displayed = statusItems.filter { it.isVideo == showVideosTab }

        if (savedTreeUri.isBlank()) {
            DmxEmptyState(
                title = "Connect WhatsApp .Statuses Folder",
                subtitle = "Tap below and select Android > media > com.whatsapp > WhatsApp > Media > .Statuses (or WhatsApp Business).",
                actionLabel = "Grant Folder Access",
                onAction = {
                    val hint = Uri.parse("content://com.android.externalstorage.documents/document/primary%3AAndroid%2Fmedia%2Fcom.whatsapp%2FWhatsApp%2FMedia%2F.Statuses")
                    folderPicker.launch(hint)
                }
            )
        } else if (displayed.isEmpty() && !isLoading) {
            DmxEmptyState(
                title = "No Statuses Viewed Yet",
                subtitle = "View a status in WhatsApp first, then tap Refresh or re-select the .Statuses folder.",
                useMutedFace = true,
                actionLabel = "Refresh",
                onAction = { scope.launch { loadStatusesFromTree(savedTreeUri) } }
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(bottom = 80.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(displayed, key = { it.uri.toString() }) { item ->
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(160.dp)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                AsyncImage(
                                    model = item.uri,
                                    contentDescription = item.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                if (item.isVideo) {
                                    Surface(
                                        color = Color.Black.copy(alpha = 0.55f),
                                        shape = CircleShape
                                    ) {
                                        Icon(
                                            Icons.Filled.PlayArrow,
                                            contentDescription = "Video Status",
                                            tint = Color.White,
                                            modifier = Modifier.padding(8.dp).size(26.dp)
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = item.name,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        val share = Intent(Intent.ACTION_SEND).apply {
                                            type = if (item.isVideo) "video/mp4" else "image/*"
                                            putExtra(Intent.EXTRA_STREAM, item.uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(share, "Share Status"))
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Filled.Share, contentDescription = "Share", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            val saved = withContext(Dispatchers.IO) {
                                                runCatching {
                                                    val outBase = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
                                                    val destDir = File(outBase, "DMXplay/Statuses").apply { if (!exists()) mkdirs() }
                                                    val finalDir = if (destDir.canWrite()) destDir else File(context.filesDir, "Statuses").apply { mkdirs() }
                                                    val outFile = File(finalDir, item.name)
                                                    context.contentResolver.openInputStream(item.uri)?.use { input ->
                                                        outFile.outputStream().use { output -> input.copyTo(output) }
                                                    }
                                                    MediaScannerConnection.scanFile(context, arrayOf(outFile.absolutePath), null, null)
                                                    outFile.name
                                                }.getOrNull()
                                            }
                                            if (saved != null) {
                                                Toast.makeText(context, "Saved $saved", Toast.LENGTH_SHORT).show()
                                            } else {
                                                Toast.makeText(context, "Could not save status", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = "Save Status", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
