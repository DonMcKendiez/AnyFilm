package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.player.DeviceMediaRepository
import com.example.recommend.RecommendationEngine
import com.example.tools.DownloadStorageHelper
import com.example.ui.components.PrimeGlassCard
import com.example.ui.components.PrimeSectionHeader
import com.example.ui.theme.*
import com.example.ui.viewmodel.CloudSyncViewModel
import com.example.ui.viewmodel.CloudUiState
import com.example.ui.viewmodel.MovieViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun UserDashboardScreen(
    viewModel: MovieViewModel,
    cloudSyncViewModel: CloudSyncViewModel? = null,
    onBack: () -> Unit,
    onOpenWatchlist: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenForYou: () -> Unit,
    onOpenLiveTvChannel: (String) -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val firebaseUser = Firebase.auth.currentUser
    val cloudProfileState = cloudSyncViewModel?.userProfileState?.collectAsStateWithLifecycle()?.value
    val cloudProfile = (cloudProfileState as? CloudUiState.Success)?.data ?: viewModel.cloudUserProfile

    val history by viewModel.historyList.collectAsState()
    val favorites by viewModel.favoritesList.collectAsState()
    val interactions by viewModel.recentInteractionsFlow.collectAsState(initial = emptyList())
    val reminders by viewModel.allRemindersFlow.collectAsState(initial = emptyList())

    var audioCount by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        viewModel.scanDownloadedFiles()
        audioCount = DeviceMediaRepository(context).scanAudioTracks().size
    }

    val groupedHistory = remember(history) { history.groupBy { it.subjectId }.map { it.value.first() } }
    val tasteDna = remember(interactions, history, favorites) {
        RecommendationEngine.computeTasteDnaSummary(interactions, history, favorites)
    }

    val displayName = cloudProfile?.displayName?.takeIf { it.isNotBlank() }
        ?: firebaseUser?.displayName?.takeIf { it.isNotBlank() }
        ?: viewModel.currentUserProfile?.nickname?.takeIf { it.isNotBlank() }
        ?: "DMXplay+ Member"
    val displayEmail = cloudProfile?.email?.takeIf { it.isNotBlank() }
        ?: firebaseUser?.email?.takeIf { it.isNotBlank() }
        ?: viewModel.currentUserProfile?.username?.takeIf { it.isNotBlank() }
        ?: "Cloud & Offline Profile"
    val avatarUrl = cloudProfile?.photoUrl?.takeIf { it.isNotBlank() }
        ?: firebaseUser?.photoUrl?.toString()?.takeIf { it.isNotBlank() }
        ?: viewModel.currentUserProfile?.avatar?.takeIf { it.isNotBlank() }

    val timeFmt = remember { SimpleDateFormat("MMM d • HH:mm", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
            .testTag("user_dashboard_screen"),
        contentPadding = PaddingValues(bottom = 112.dp)
    ) {
        // Top Header Bar
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        onClick = onBack,
                        shape = CircleShape,
                        color = ObsidianCard,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "User Dashboard",
                            color = TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Account • Taste DNA • Reminders",
                            color = OneUiCyan,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Surface(
                    onClick = {
                        viewModel.refreshWatchlist()
                        viewModel.scanDownloadedFiles()
                        Toast.makeText(context, "Dashboard refreshed", Toast.LENGTH_SHORT).show()
                    },
                    shape = CircleShape,
                    color = OneUiBlue.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, OneUiBlue.copy(alpha = 0.45f))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Icon(Icons.Filled.Sync, contentDescription = "Sync Now", tint = OneUiBlue, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Sync", color = OneUiBlue, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Hero Profile Summary Card
        item {
            PrimeGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                shape = RoundedCornerShape(24.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                listOf(OneUiBlue.copy(alpha = 0.18f), Color.Transparent)
                            )
                        )
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        if (avatarUrl != null) {
                            AsyncImage(
                                model = avatarUrl,
                                contentDescription = displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Image(
                                painter = painterResource(id = R.drawable.ic_default_avatar),
                                contentDescription = "Avatar",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(14.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = displayName,
                            color = TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = displayEmail,
                            color = TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFF22C55E).copy(alpha = 0.18f)
                            ) {
                                Text(
                                    text = viewModel.cloudSyncStatus,
                                    color = Color(0xFF4ADE80),
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = OneUiBlue.copy(alpha = 0.2f)
                            ) {
                                Text(
                                    text = tasteDna.preferredFormat + " Fan",
                                    color = OneUiCyan,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Metrics 2x2 Row
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DashboardStatTile(
                        icon = Icons.Filled.History,
                        label = "Watched",
                        value = "${groupedHistory.size}",
                        tint = OneUiBlue,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenHistory
                    )
                    DashboardStatTile(
                        icon = Icons.Filled.Bookmark,
                        label = "Watchlist",
                        value = "${favorites.size}",
                        tint = OneUiCyan,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenWatchlist
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DashboardStatTile(
                        icon = Icons.Filled.NotificationsActive,
                        label = "Reminders",
                        value = "${reminders.size}",
                        tint = Color(0xFFF59E0B),
                        modifier = Modifier.weight(1f),
                        onClick = {}
                    )
                    DashboardStatTile(
                        icon = Icons.Filled.FolderCopy,
                        label = "Offline Files",
                        value = "${viewModel.downloadedFiles.size + audioCount}",
                        tint = Color(0xFF10B981),
                        modifier = Modifier.weight(1f),
                        onClick = onOpenDownloads
                    )
                }
            }
        }

        // Taste DNA Card (TikTok Recommendation Profile)
        item {
            Spacer(modifier = Modifier.height(6.dp))
            PrimeSectionHeader(
                title = "Your Taste DNA",
                actionText = "Open Reels",
                onActionClick = onOpenForYou
            )
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Built from ${tasteDna.totalSignals} watch, favorite, dwell & skip signals",
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                    TasteBarRow("Movies", tasteDna.movieAffinityPct, OneUiBlue)
                    TasteBarRow("Series", tasteDna.seriesAffinityPct, OneUiCyan)
                    TasteBarRow("Anime", tasteDna.animeAffinityPct, Color(0xFFEC4899))

                    if (tasteDna.topGenres.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(tasteDna.topGenres) { (genreName, _) ->
                                Surface(
                                    shape = CircleShape,
                                    color = OneUiBlue.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, OneUiBlue.copy(alpha = 0.35f))
                                ) {
                                    Text(
                                        text = genreName,
                                        color = TextPrimary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Scheduled Reminders List
        item {
            Spacer(modifier = Modifier.height(16.dp))
            PrimeSectionHeader(title = "Scheduled Reminders (${reminders.size})")
        }

        if (reminders.isEmpty()) {
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.NotificationsNone, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "No scheduled alerts yet. Tap the bell on Live TV programmes, upcoming movies, or series!",
                            color = TextSecondary,
                            fontSize = 12.5.sp
                        )
                    }
                }
            }
        } else {
            items(reminders, key = { it.id }) { rem ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 5.dp)
                        .clickable {
                            if (rem.reminderType == "EPG_PROGRAMME" && rem.channelId.isNotBlank()) {
                                onOpenLiveTvChannel(rem.channelId)
                            } else if (rem.subjectId.isNotBlank()) {
                                viewModel.selectSubject(
                                    com.example.data.model.MovieSubject(
                                        id = rem.subjectId,
                                        name = rem.title,
                                        poster = rem.posterOrLogoUrl,
                                        isTvShow = rem.isTvShow
                                    )
                                )
                            }
                        },
                    colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = OneUiBlue.copy(alpha = 0.16f),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = when (rem.reminderType) {
                                        "EPG_PROGRAMME" -> Icons.Filled.LiveTv
                                        "TRACKED_SERIES" -> Icons.Filled.Tv
                                        else -> Icons.Filled.Movie
                                    },
                                    contentDescription = null,
                                    tint = OneUiBlue,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = rem.title,
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = rem.subtitle.ifBlank { rem.channelName },
                                color = TextSecondary,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = timeFmt.format(Date(rem.triggerAtMs)),
                                color = OneUiCyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        IconButton(onClick = { viewModel.cancelReminderById(context, rem.id) }) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Cancel Reminder", tint = TextSecondary)
                        }
                    }
                }
            }
        }

        // Downloads Folder Info Card
        item {
            Spacer(modifier = Modifier.height(16.dp))
            PrimeGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clickable { onOpenDownloads() },
                shape = RoundedCornerShape(20.dp)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = OneUiCyan, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Offline Storage: Downloads/${DownloadStorageHelper.ROOT_FOLDER}",
                            color = TextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Movies in DMXplay • Series in DMXplay/{Serie Name} • Music in DMXplay/Music",
                            color = TextSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = TextSecondary)
                }
            }
        }

        // Sign Out Pill
        if (firebaseUser != null || viewModel.isLoggedIn) {
            item {
                Spacer(modifier = Modifier.height(22.dp))
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Button(
                        onClick = {
                            viewModel.signOutFirebaseSession(credentialManager) {
                                Toast.makeText(context, "Signed out", Toast.LENGTH_SHORT).show()
                                onBack()
                            }
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = CoralRed, contentColor = Color.White),
                        modifier = Modifier
                            .fillMaxWidth(0.86f)
                            .height(48.dp)
                    ) {
                        Icon(Icons.Filled.Logout, contentDescription = "Sign Out", modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Sign Out", fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun DashboardStatTile(
    icon: ImageVector,
    label: String,
    value: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = ObsidianCard),
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = tint.copy(alpha = 0.16f),
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(19.dp))
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(value, color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Text(label, color = TextSecondary, fontSize = 11.5.sp)
            }
        }
    }
}

@Composable
private fun TasteBarRow(label: String, pct: Int, color: Color) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text("$pct%", color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { (pct / 100f).coerceIn(0.02f, 1f) },
            color = color,
            trackColor = Color.White.copy(alpha = 0.08f),
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
        )
    }
}
