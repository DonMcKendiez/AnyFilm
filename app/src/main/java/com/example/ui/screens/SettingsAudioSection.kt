package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.PreferencesManager
import com.example.player.AudioPlayerManager
import com.example.ui.components.OneUiSlider
import com.example.ui.components.PrimeGlassCard
import com.example.ui.screens.player.EqualizerDialog
import com.example.ui.theme.*
import kotlin.math.roundToInt

@Composable
fun SettingsAudioSection(
    onNavigateToPlayer: () -> Unit = {},
    onNavigateToDownloads: () -> Unit = {},
    onNavigateToStatusSaver: () -> Unit = {},
    onNavigateToMp3Converter: () -> Unit = {},
    onNavigateToVault: () -> Unit = {}
) {
    val context = LocalContext.current
    val prefs = remember(context) { PreferencesManager(context) }

    var lyricsStyle by remember { mutableStateOf(prefs.lyricsAnimationStyle) }
    var autoFetchLyrics by remember { mutableStateOf(prefs.autoFetchLyrics) }
    var crossfadeEnabled by remember { mutableStateOf(prefs.crossfadeEnabled) }
    var crossfadeMs by remember { mutableStateOf(prefs.crossfadeDurationMs) }
    var autoPip by remember { mutableStateOf(prefs.autoPipEnabled) }
    var lockscreenControls by remember { mutableStateOf(prefs.lockscreenControlsEnabled) }
    var playbackOrientation by remember { mutableStateOf(prefs.playbackOrientation) }
    var downloadMobileData by remember { mutableStateOf(prefs.downloadOverMobileData) }
    var biometricVault by remember { mutableStateOf(prefs.biometricVaultEnabled) }
    var showEqualizer by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        AudioPlayerManager.initIfNeeded(context)
        AudioPlayerManager.refreshPreferences(context)
    }

    if (showEqualizer) {
        EqualizerDialog(onDismiss = { showEqualizer = false })
    }

    Spacer(modifier = Modifier.height(18.dp))

    // OFFLINE UTILITIES & MEDIA TOOLS
    Text(
        text = "OFFLINE PLAYER & TOOLS",
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        color = TextSecondary.copy(alpha = 0.8f),
        letterSpacing = 1.sp,
        modifier = Modifier.padding(start = 6.dp, bottom = 8.dp)
    )

    PrimeGlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp)
    ) {
        val quickTools = listOf(
            Triple("Offline Music & Video Player", "Lark & Visha Engine • Lyrics", Icons.Filled.LibraryMusic to onNavigateToPlayer),
            Triple("Video Downloader & Browser", "YouTube, Shorts, Reels & Web", Icons.Filled.Download to onNavigateToDownloads),
            Triple("WhatsApp Status Saver", "Save photo & video statuses", Icons.Filled.PhotoLibrary to onNavigateToStatusSaver),
            Triple("Video to MP3 Converter", "Extract crisp M4A/AAC audio", Icons.Filled.Audiotrack to onNavigateToMp3Converter),
            Triple("Private Biometric Vault", "PIN + Fingerprint protected folder", Icons.Filled.Lock to onNavigateToVault)
        )
        quickTools.forEachIndexed { idx, (title, subtitle, iconAndAction) ->
            SettingsUtilityRow(
                icon = iconAndAction.first,
                title = title,
                subtitle = subtitle,
                onClick = iconAndAction.second
            )
            if (idx < quickTools.lastIndex) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                    modifier = Modifier.padding(horizontal = 14.dp)
                )
            }
        }
    }

    Spacer(modifier = Modifier.height(18.dp))

    // PLAYER, AUDIO & LYRICS ENGINE
    Text(
        text = "PLAYER, LYRICS & SYSTEM",
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        color = TextSecondary.copy(alpha = 0.8f),
        letterSpacing = 1.sp,
        modifier = Modifier.padding(start = 6.dp, bottom = 8.dp)
    )

    PrimeGlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Synced Lyrics Animation Selector
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Lyrics,
                        contentDescription = "Lyrics Style",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Lyrics Animation Style",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        Text(
                            text = "Customize Spotify-style live lyric transitions",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                val styles = listOf(
                    PreferencesManager.LYRIC_STYLE_SPOTIFY_FOCUS to "Spotify Focus",
                    PreferencesManager.LYRIC_STYLE_KARAOKE_SWEEP to "Karaoke Sweep",
                    PreferencesManager.LYRIC_STYLE_WAVEFORM_PULSE to "Waveform Pulse",
                    PreferencesManager.LYRIC_STYLE_KINETIC_SLIDE to "Kinetic Slide"
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    styles.forEach { (id, label) ->
                        val selected = lyricsStyle == id
                        FilterChip(
                            selected = selected,
                            onClick = {
                                lyricsStyle = id
                                prefs.lyricsAnimationStyle = id
                                AudioPlayerManager.refreshPreferences(context)
                            },
                            label = {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            shape = CircleShape,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = Color.White,
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                labelColor = TextSecondary
                            ),
                            border = BorderStroke(
                                1.dp,
                                if (selected) Color.Transparent else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                            )
                        )
                    }
                }
            }

            SettingsDivider()

            // Auto-Fetch Online Lyrics Toggle
            SettingsToggleRow(
                icon = Icons.Filled.AutoAwesome,
                title = "Auto-Fetch Online Lyrics",
                subtitle = "Query LRCLIB & AI lyric fallback for offline audio",
                checked = autoFetchLyrics,
                onCheckedChange = {
                    autoFetchLyrics = it
                    prefs.autoFetchLyrics = it
                    AudioPlayerManager.refreshPreferences(context)
                }
            )

            SettingsDivider()

            // 10-Band Equalizer Launcher
            SettingsUtilityRow(
                icon = Icons.Filled.Equalizer,
                title = "10-Band Equalizer & Bass Boost",
                subtitle = if (AudioPlayerManager.eqEnabled) "Active: ${AudioPlayerManager.eqPresetName}" else "Off • Hardware AudioFX",
                onClick = { showEqualizer = true }
            )

            SettingsDivider()

            // Crossfade Switch + Duration Slider
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.GraphicEq,
                            contentDescription = "Crossfade",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Seamless Crossfade",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                            Text(
                                text = if (crossfadeEnabled) "${(crossfadeMs / 1000f)}s track overlap" else "Off",
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                        }
                    }
                    Switch(
                        checked = crossfadeEnabled,
                        onCheckedChange = {
                            crossfadeEnabled = it
                            AudioPlayerManager.setCrossfadeConfig(it, crossfadeMs)
                        }
                    )
                }

                if (crossfadeEnabled) {
                    Spacer(modifier = Modifier.height(6.dp))
                    OneUiSlider(
                        value = (crossfadeMs / 1000f),
                        onValueChange = { secs ->
                            val snapped = (secs * 2).roundToInt() * 500
                            crossfadeMs = snapped.coerceIn(500, 12000)
                            AudioPlayerManager.setCrossfadeConfig(true, crossfadeMs)
                        },
                        valueRange = 0.5f..12f
                    )
                }
            }

            SettingsDivider()

            // Playback Orientation Pill Selector
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.ScreenRotation,
                        contentDescription = "Playback Orientation",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Player Orientation",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        Text(
                            text = "Choose how fullscreen video aligns",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val options = listOf(
                        PreferencesManager.ORIENTATION_SYSTEM to "Follow System",
                        PreferencesManager.ORIENTATION_VIDEO to "Follow Video (Landscape)"
                    )
                    options.forEach { (id, label) ->
                        val selected = playbackOrientation == id
                        FilterChip(
                            selected = selected,
                            onClick = {
                                playbackOrientation = id
                                prefs.playbackOrientation = id
                            },
                            label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                            shape = CircleShape,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = Color.White,
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                labelColor = TextSecondary
                            ),
                            border = BorderStroke(
                                1.dp,
                                if (selected) Color.Transparent else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                            )
                        )
                    }
                }
            }

            SettingsDivider()

            SettingsToggleRow(
                icon = Icons.Filled.PictureInPictureAlt,
                title = "Auto Picture-in-Picture",
                subtitle = "Float video player automatically when leaving app",
                checked = autoPip,
                onCheckedChange = {
                    autoPip = it
                    prefs.autoPipEnabled = it
                }
            )

            SettingsDivider()

            SettingsToggleRow(
                icon = Icons.Filled.NotificationsActive,
                title = "Lockscreen Media Controls",
                subtitle = "Show album art & transport buttons on lockscreen",
                checked = lockscreenControls,
                onCheckedChange = {
                    lockscreenControls = it
                    prefs.lockscreenControlsEnabled = it
                }
            )

            SettingsDivider()

            SettingsToggleRow(
                icon = Icons.Filled.SignalCellularAlt,
                title = "Download over Mobile Data",
                subtitle = "Allow extractor downloads without Wi-Fi",
                checked = downloadMobileData,
                onCheckedChange = {
                    downloadMobileData = it
                    prefs.downloadOverMobileData = it
                }
            )

            SettingsDivider()

            SettingsToggleRow(
                icon = Icons.Filled.Fingerprint,
                title = "Biometric Private Vault Unlock",
                subtitle = "Use fingerprint / face unlock in addition to PIN",
                checked = biometricVault,
                onCheckedChange = {
                    biometricVault = it
                    prefs.biometricVaultEnabled = it
                }
            )
        }
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
        modifier = Modifier.padding(horizontal = 14.dp)
    )
}

@Composable
private fun SettingsUtilityRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = TextSecondary
            )
        }
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = TextSecondary,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag("toggle_${title.lowercase().replace(' ', '_')}")
        )
    }
}
