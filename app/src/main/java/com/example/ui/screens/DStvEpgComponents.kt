package com.example.ui.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.EpgProgramme
import com.example.data.model.IptvGuideChannel
import com.example.data.model.UnifiedChannel
import com.example.ui.theme.CoralRed
import com.example.ui.theme.OneUiBlue
import com.example.ui.theme.OneUiCyan
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val DP_PER_MINUTE = 3.2f
private val CHANNEL_COLUMN_WIDTH = 128.dp

fun formatClockTime(timeMs: Long): String {
    val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
    return sdf.format(Date(timeMs))
}

@Composable
fun DStvFeaturedHeroCard(
    guideChannel: IptvGuideChannel,
    nowMs: Long,
    isNextReminded: Boolean,
    onWatchNow: () -> Unit,
    onToggleRemindNext: (EpgProgramme) -> Unit
) {
    val ch = guideChannel.channel
    val current = guideChannel.currentProgramme(nowMs)
    val next = guideChannel.nextProgramme(nowMs)

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .border(1.dp, OneUiBlue.copy(alpha = 0.35f), RoundedCornerShape(24.dp))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color(0xFF0E2334),
                            Color(0xFF0A141B),
                            Color(0xFF091118)
                        )
                    )
                )
                .padding(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Background-free channel logo inside glass ring
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .padding(6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!ch.logo.isNullOrBlank()) {
                            ChannelLogoImage(
                                logoUrl = ch.logo,
                                contentDescription = ch.name,
                                placeholderColor = Color.Transparent,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.LiveTv,
                                contentDescription = ch.name,
                                tint = OneUiBlue
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(CoralRed)
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("LIVE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
                            }
                            Text(
                                text = "CH ${guideChannel.channelNumber}",
                                color = OneUiCyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "• ${ch.category}",
                                color = Color.White.copy(alpha = 0.65f),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = ch.name,
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (current != null) {
                            Text(
                                text = "Now: ${current.title} (${formatClockTime(current.startTimeMs)}–${formatClockTime(current.endTimeMs)})",
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (current != null) {
                    LinearProgressIndicator(
                        progress = { current.progressFraction(nowMs) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape),
                        color = OneUiBlue,
                        trackColor = Color.White.copy(alpha = 0.12f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onWatchNow,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = OneUiBlue, contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        modifier = Modifier.height(40.dp).testTag("dstv_watch_live_button")
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Watch Live", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }

                    if (next != null) {
                        OutlinedButton(
                            onClick = { onToggleRemindNext(next) },
                            shape = CircleShape,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (isNextReminded) OneUiCyan else Color.White.copy(alpha = 0.25f)
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (isNextReminded) OneUiBlue.copy(alpha = 0.18f) else Color.Transparent,
                                contentColor = Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f).height(40.dp)
                        ) {
                            Icon(
                                imageVector = if (isNextReminded) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsNone,
                                contentDescription = "Remind Next",
                                tint = if (isNextReminded) OneUiCyan else Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isNextReminded) "Reminded • ${formatClockTime(next.startTimeMs)}"
                                else "Next: ${next.title}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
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

@Composable
fun DStvEpgGuideGrid(
    guideChannels: List<IptvGuideChannel>,
    favoriteIds: Set<String>,
    remindedProgrammeIds: Set<String>,
    nowMs: Long,
    horizontalScrollState: ScrollState,
    selectedChannelId: String?,
    onToggleFavorite: (UnifiedChannel) -> Unit,
    onSelectChannel: (IptvGuideChannel) -> Unit,
    onSelectProgramme: (IptvGuideChannel, EpgProgramme) -> Unit
) {
    // Timeline anchor: align 30 minutes before current half-hour so live show + 18-24h ahead are cleanly visible
    val timelineOriginMs = remember(nowMs / 1_800_000L) {
        val halfHour = (nowMs / 1_800_000L) * 1_800_000L
        halfHour - 1_800_000L
    }
    val totalSlots = 48 // 24 hours in 30-min increments
    val slotWidthDp = (30 * DP_PER_MINUTE).dp
    val nowOffsetDp = (((nowMs - timelineOriginMs).coerceAtLeast(0L) / 60_000f) * DP_PER_MINUTE).dp

    Column(modifier = Modifier.fillMaxSize()) {
        // Sticky Time Axis Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF0C151B))
                .border(0.5.dp, Color.White.copy(alpha = 0.08f))
        ) {
            Box(
                modifier = Modifier
                    .width(CHANNEL_COLUMN_WIDTH)
                    .height(38.dp)
                    .background(Color(0xFF0F1B24))
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = "CHANNELS",
                    color = OneUiCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .horizontalScroll(horizontalScrollState)
            ) {
                Row(modifier = Modifier.fillMaxHeight()) {
                    for (slot in 0 until totalSlots) {
                        val slotMs = timelineOriginMs + slot * 1_800_000L
                        val isNowSlot = nowMs in slotMs until (slotMs + 1_800_000L)
                        Box(
                            modifier = Modifier
                                .width(slotWidthDp)
                                .fillMaxHeight()
                                .border(0.5.dp, Color.White.copy(alpha = 0.06f))
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                text = if (isNowSlot) "NOW • ${formatClockTime(slotMs)}" else formatClockTime(slotMs),
                                color = if (isNowSlot) OneUiCyan else Color.White.copy(alpha = 0.72f),
                                fontSize = 11.5.sp,
                                fontWeight = if (isNowSlot) FontWeight.ExtraBold else FontWeight.Medium
                            )
                        }
                    }
                }
                // Live needle tick in header
                Box(
                    modifier = Modifier
                        .offset(x = nowOffsetDp)
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(OneUiBlue)
                )
            }
        }

        // Scrollable Channel Rows
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 110.dp)
        ) {
            itemsIndexed(
                items = guideChannels,
                key = { idx, item -> "${item.channel.id}_${item.channelNumber}_$idx" }
            ) { _, guideChannel ->
                val ch = guideChannel.channel
                val isFav = ch.id in favoriteIds
                val isHighlighted = ch.id == selectedChannelId

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(74.dp)
                        .background(if (isHighlighted) OneUiBlue.copy(alpha = 0.08f) else Color.Transparent)
                        .border(0.5.dp, Color.White.copy(alpha = 0.05f)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Left Sticky Channel Pill
                    Row(
                        modifier = Modifier
                            .width(CHANNEL_COLUMN_WIDTH)
                            .fillMaxHeight()
                            .background(if (isHighlighted) Color(0xFF102537) else Color(0xFF0C151B))
                            .clickable { onSelectChannel(guideChannel) }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.width(34.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "${guideChannel.channelNumber}",
                                color = OneUiCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Box(
                                modifier = Modifier.size(28.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (!ch.logo.isNullOrBlank()) {
                                    ChannelLogoImage(
                                        logoUrl = ch.logo,
                                        contentDescription = ch.name,
                                        placeholderColor = Color.Transparent,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        Icons.Filled.Tv,
                                        contentDescription = ch.name,
                                        tint = Color.White.copy(alpha = 0.6f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ch.name,
                                color = Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                lineHeight = 14.sp,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Icon(
                                imageVector = if (isFav) Icons.Filled.Star else Icons.Filled.StarBorder,
                                contentDescription = "Favorite Channel",
                                tint = if (isFav) Color(0xFFFACC15) else Color.White.copy(alpha = 0.4f),
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable { onToggleFavorite(ch) }
                            )
                        }
                    }

                    // Horizontal Programme Timeline Cells
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .horizontalScroll(horizontalScrollState)
                    ) {
                        val visibleProgs = remember(guideChannel.programmes, timelineOriginMs) {
                            val endHorizon = timelineOriginMs + totalSlots * 1_800_000L
                            guideChannel.programmes.filter { it.endTimeMs > timelineOriginMs && it.startTimeMs < endHorizon }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Leading spacer if first visible programme starts after timelineOriginMs
                            val firstStart = visibleProgs.firstOrNull()?.startTimeMs ?: timelineOriginMs
                            if (firstStart > timelineOriginMs) {
                                val gapMins = ((firstStart - timelineOriginMs) / 60_000f).coerceAtLeast(0f)
                                Spacer(modifier = Modifier.width((gapMins * DP_PER_MINUTE).dp))
                            }

                            visibleProgs.forEach { prog ->
                                val clippedStart = maxOf(prog.startTimeMs, timelineOriginMs)
                                val clippedMins = ((prog.endTimeMs - clippedStart) / 60_000f).coerceAtLeast(15f)
                                val cellWidth = (clippedMins * DP_PER_MINUTE).dp
                                val isLive = nowMs in prog.startTimeMs until prog.endTimeMs
                                val isReminded = prog.id in remindedProgrammeIds

                                Box(
                                    modifier = Modifier
                                        .width(cellWidth)
                                        .fillMaxHeight()
                                        .padding(end = 3.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            when {
                                                isLive -> OneUiBlue.copy(alpha = 0.22f)
                                                isReminded -> Color(0xFF132D42)
                                                else -> Color(0xFF121C24)
                                            }
                                        )
                                        .border(
                                            width = if (isLive || isReminded) 1.dp else 0.5.dp,
                                            color = when {
                                                isLive -> OneUiBlue
                                                isReminded -> OneUiCyan.copy(alpha = 0.8f)
                                                else -> Color.White.copy(alpha = 0.08f)
                                            },
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .clickable { onSelectProgramme(guideChannel, prog) }
                                        .padding(horizontal = 9.dp, vertical = 6.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxSize(),
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = if (isLive) "ON NOW • ${formatClockTime(prog.startTimeMs)}"
                                                else "${formatClockTime(prog.startTimeMs)}–${formatClockTime(prog.endTimeMs)}",
                                                color = if (isLive) OneUiCyan else Color.White.copy(alpha = 0.6f),
                                                fontSize = 10.sp,
                                                fontWeight = if (isLive) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1
                                            )
                                            if (isReminded) {
                                                Icon(
                                                    imageVector = Icons.Filled.NotificationsActive,
                                                    contentDescription = "Reminder Set",
                                                    tint = OneUiCyan,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                        }

                                        Text(
                                            text = prog.title,
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )

                                        if (isLive) {
                                            LinearProgressIndicator(
                                                progress = { prog.progressFraction(nowMs) },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(3.dp)
                                                    .clip(CircleShape),
                                                color = OneUiBlue,
                                                trackColor = Color.White.copy(alpha = 0.14f)
                                            )
                                        } else {
                                            Text(
                                                text = "${prog.category} • ${prog.ratingBadge}",
                                                color = Color.White.copy(alpha = 0.5f),
                                                fontSize = 10.sp,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Vertical current-time indicator line across this channel row
                        Box(
                            modifier = Modifier
                                .offset(x = nowOffsetDp)
                                .width(2.dp)
                                .fillMaxHeight()
                                .background(OneUiBlue.copy(alpha = 0.65f))
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DStvProgrammeDetailSheet(
    guideChannel: IptvGuideChannel,
    programme: EpgProgramme,
    nowMs: Long,
    isReminded: Boolean,
    onTuneChannel: () -> Unit,
    onToggleReminder: () -> Unit,
    onDismiss: () -> Unit
) {
    val ch = guideChannel.channel
    val isLive = nowMs in programme.startTimeMs until programme.endTimeMs
    val startsInMinutes = ((programme.startTimeMs - nowMs) / 60_000L).coerceAtLeast(0L)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0E1821),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .padding(6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (!ch.logo.isNullOrBlank()) {
                        ChannelLogoImage(
                            logoUrl = ch.logo,
                            contentDescription = ch.name,
                            placeholderColor = Color.Transparent,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(Icons.Filled.Tv, contentDescription = ch.name, tint = OneUiBlue)
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "CH ${guideChannel.channelNumber} • ${ch.name}",
                        color = OneUiCyan,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = programme.title,
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = {},
                    label = {
                        Text(
                            text = "${formatClockTime(programme.startTimeMs)} – ${formatClockTime(programme.endTimeMs)}",
                            fontSize = 12.sp
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Filled.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    shape = CircleShape
                )
                AssistChip(
                    onClick = {},
                    label = { Text(programme.category, fontSize = 12.sp) },
                    shape = CircleShape
                )
                if (!isLive && startsInMinutes > 0) {
                    AssistChip(
                        onClick = {},
                        label = {
                            val h = startsInMinutes / 60
                            val m = startsInMinutes % 60
                            Text(if (h > 0) "In ${h}h ${m}m" else "In ${m}m", fontSize = 12.sp, color = OneUiCyan)
                        },
                        shape = CircleShape
                    )
                }
            }

            Text(
                text = programme.description,
                color = Color.White.copy(alpha = 0.8f),
                fontSize = 14.sp,
                lineHeight = 20.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onTuneChannel,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = OneUiBlue, contentColor = Color.White),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isLive) "Watch Live" else "Tune Channel", fontWeight = FontWeight.Bold)
                }

                if (!isLive && programme.startTimeMs > nowMs) {
                    OutlinedButton(
                        onClick = onToggleReminder,
                        shape = CircleShape,
                        border = androidx.compose.foundation.BorderStroke(1.dp, if (isReminded) OneUiCyan else OneUiBlue),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (isReminded) OneUiBlue.copy(alpha = 0.2f) else Color.Transparent,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("epg_remind_me_button")
                    ) {
                        Icon(
                            imageVector = if (isReminded) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsNone,
                            contentDescription = "Remind Me",
                            tint = if (isReminded) OneUiCyan else Color.White
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isReminded) "Reminder Set" else "Remind Me", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
