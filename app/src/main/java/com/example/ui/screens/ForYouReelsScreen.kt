package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.MovieSubject
import com.example.data.network.TmdbOttService
import com.example.recommend.RecommendationEngine
import com.example.ui.components.DmxWaveformLoader
import com.example.ui.theme.*
import com.example.ui.viewmodel.MovieViewModel
import kotlinx.coroutines.delay

@Composable
fun ForYouReelsScreen(
    viewModel: MovieViewModel,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val interactions by viewModel.recentInteractionsFlow.collectAsState(initial = emptyList())
    val history by viewModel.historyList.collectAsState()
    val favorites by viewModel.favoritesList.collectAsState()
    val categorySections by viewModel.categorySections.collectAsState()
    val trending by viewModel.trendingMovies.collectAsState()
    val upcoming = viewModel.upcomingReleases

    LaunchedEffect(Unit) {
        viewModel.loadUpcomingReleases()
    }

    var shuffleSeed by remember { mutableIntStateOf(0) }

    val feedItems = remember(
        categorySections,
        trending,
        upcoming,
        interactions.size,
        favorites.size,
        shuffleSeed
    ) {
        val rawPool = buildList {
            addAll(trending)
            categorySections.forEach { sec -> addAll(sec.items) }
            addAll(upcoming)
        }
        val ranked = RecommendationEngine.rankCandidates(
            candidates = rawPool,
            interactions = interactions,
            history = history,
            favorites = favorites,
            excludeWatched = false
        )
        if (shuffleSeed == 0 || ranked.size <= 3) ranked
        else {
            val offset = (shuffleSeed * 3) % ranked.size
            ranked.drop(offset) + ranked.take(offset)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (feedItems.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    DmxWaveformLoader(modifier = Modifier.size(64.dp))
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        "Personalizing your For You feed...",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                }
            }
        } else {
            val pagerState = rememberPagerState(pageCount = { feedItems.size })

            // Dwell & quick-skip engagement telemetry for TikTok-style ranking loop
            var lastPageIndex by remember { mutableIntStateOf(0) }
            var pageEnteredAtMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
            var dwellLoggedForPage by remember { mutableStateOf(false) }

            LaunchedEffect(pagerState.currentPage) {
                val now = System.currentTimeMillis()
                if (pagerState.currentPage != lastPageIndex && lastPageIndex in feedItems.indices) {
                    val elapsed = now - pageEnteredAtMs
                    if (elapsed < 2200L && !dwellLoggedForPage) {
                        viewModel.logInteraction(
                            feedItems[lastPageIndex].subject,
                            RecommendationEngine.ACTION_SKIP
                        )
                    }
                }
                lastPageIndex = pagerState.currentPage
                pageEnteredAtMs = System.currentTimeMillis()
                dwellLoggedForPage = false

                delay(5000L)
                if (pagerState.currentPage == lastPageIndex && lastPageIndex in feedItems.indices) {
                    dwellLoggedForPage = true
                    viewModel.logInteraction(
                        feedItems[lastPageIndex].subject,
                        RecommendationEngine.ACTION_TRAILER_DWELL
                    )
                }
            }

            VerticalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("for_you_vertical_pager")
            ) { pageIndex ->
                val rankedItem = feedItems[pageIndex]
                val subject = rankedItem.subject
                val isFav by viewModel.isFavoriteFlow(subject.id).collectAsState(false)
                val isReminded by viewModel.isReminderSetFlow("subj_${subject.id}").collectAsState(false)

                var showDoubleTapHeart by remember { mutableStateOf(false) }
                var trailerKey by remember(subject.id) { mutableStateOf<String?>(null) }

                LaunchedEffect(subject.id, pagerState.currentPage) {
                    if (kotlin.math.abs(pagerState.currentPage - pageIndex) <= 1 && trailerKey == null) {
                        trailerKey = TmdbOttService.fetchTrailerYoutubeKey(subject.name, subject.isTvShow)
                    }
                }

                LaunchedEffect(showDoubleTapHeart) {
                    if (showDoubleTapHeart) {
                        delay(700)
                        showDoubleTapHeart = false
                    }
                }

                val infiniteTransition = rememberInfiniteTransition(label = "reel_kenburns")
                val scale by infiniteTransition.animateFloat(
                    initialValue = 1.0f,
                    targetValue = 1.09f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 12000, easing = LinearEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "reel_scale"
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(subject.id) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (!isFav) {
                                        viewModel.toggleFavorite(subject)
                                    }
                                    showDoubleTapHeart = true
                                }
                            )
                        }
                ) {
                    val imageUrl = subject.backdrop?.ifBlank { null } ?: subject.poster
                    AsyncImage(
                        model = com.example.util.ImageOptimizer.getOptimalUrl(imageUrl, 1080),
                        contentDescription = subject.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale
                            )
                    )

                    // Rich cinematic top & bottom scrim
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = 0.56f),
                                        Color.Transparent,
                                        Color.Black.copy(alpha = 0.42f),
                                        Color.Black.copy(alpha = 0.94f)
                                    )
                                )
                            )
                    )

                    // Double-tap heart pop
                    AnimatedVisibility(
                        visible = showDoubleTapHeart,
                        enter = scaleIn(tween(220)) + fadeIn(tween(150)),
                        exit = scaleOut(tween(250)) + fadeOut(tween(250)),
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Favorite,
                            contentDescription = null,
                            tint = OneUiBlue,
                            modifier = Modifier.size(96.dp)
                        )
                    }

                    // Bottom-left metadata, Taste DNA match badge & Play pill
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(0.78f)
                            .navigationBarsPadding()
                            .padding(start = 18.dp, bottom = 28.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = OneUiBlue.copy(alpha = 0.24f),
                            border = BorderStroke(1.dp, OneUiBlue.copy(alpha = 0.65f))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    tint = OneUiCyan,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "${rankedItem.matchPercent}% Match • ${rankedItem.reasonBadge}",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = subject.name,
                            color = Color.White,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Color.White.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = when {
                                        subject.id.startsWith("anifam_") -> "Anime"
                                        subject.isTvShow -> "Series"
                                        else -> "Movie"
                                    },
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }
                            subject.year?.takeIf { it.isNotBlank() }?.let { y ->
                                Text(y, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                            }
                            subject.rating?.takeIf { it.isNotBlank() && it != "0.0" }?.let { r ->
                                Surface(
                                    shape = CircleShape,
                                    color = Color(0xFFF5C518)
                                ) {
                                    Text(
                                        text = "★ $r",
                                        color = Color.Black,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        if (subject.description.isNotBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = subject.description,
                                color = Color.White.copy(alpha = 0.84f),
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    viewModel.logInteraction(subject, RecommendationEngine.ACTION_REPLAY)
                                    viewModel.selectSubject(subject)
                                },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = OneUiBlue,
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                                modifier = Modifier.height(42.dp)
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Watch Now", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                            }

                            if (!trailerKey.isNullOrBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        viewModel.logInteraction(subject, RecommendationEngine.ACTION_TRAILER_DWELL)
                                        try {
                                            context.startActivity(
                                                Intent(
                                                    Intent.ACTION_VIEW,
                                                    Uri.parse("https://www.youtube.com/watch?v=$trailerKey")
                                                )
                                            )
                                        } catch (_: Exception) {
                                            Toast.makeText(context, "Unable to open trailer", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.4f)),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = Color.White.copy(alpha = 0.12f),
                                        contentColor = Color.White
                                    ),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                    modifier = Modifier.height(42.dp)
                                ) {
                                    Icon(Icons.Filled.OndemandVideo, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Trailer", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                }
                            }
                        }
                    }

                    // Right-edge vertical glass capsule action rail
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .navigationBarsPadding()
                            .padding(end = 14.dp, bottom = 36.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        ReelActionPill(
                            icon = if (isFav) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                            label = if (isFav) "Saved" else "Save",
                            highlighted = isFav,
                            onClick = { viewModel.toggleFavorite(subject) }
                        )
                        ReelActionPill(
                            icon = if (isReminded) Icons.Filled.NotificationsActive else Icons.Outlined.Notifications,
                            label = if (isReminded) "Alerted" else "Remind",
                            highlighted = isReminded,
                            onClick = { viewModel.toggleSubjectReminder(context, subject) }
                        )
                        ReelActionPill(
                            icon = Icons.Filled.Info,
                            label = "Details",
                            highlighted = false,
                            onClick = { viewModel.selectSubject(subject) }
                        )
                        ReelActionPill(
                            icon = Icons.Filled.Share,
                            label = "Share",
                            highlighted = false,
                            onClick = {
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, "Watch ${subject.name} on DMXplay+ https://dmxplay.site")
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "Share title"))
                            }
                        )
                    }
                }
            }
        }

        // Top Overlay Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                onClick = onBack,
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.52f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                modifier = Modifier.size(42.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
            }

            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.52f),
                border = BorderStroke(1.dp, OneUiBlue.copy(alpha = 0.55f))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Whatshot,
                        contentDescription = null,
                        tint = OneUiCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "For You Reels",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }

            Surface(
                onClick = { shuffleSeed++ },
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.52f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                modifier = Modifier.size(42.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh Feed", tint = Color.White, modifier = Modifier.size(19.dp))
                }
            }
        }
    }
}

@Composable
private fun ReelActionPill(
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = if (highlighted) OneUiBlue.copy(alpha = 0.88f) else Color.Black.copy(alpha = 0.48f),
            border = BorderStroke(1.dp, if (highlighted) OneUiCyan else Color.White.copy(alpha = 0.28f)),
            modifier = Modifier.size(46.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = Color.White,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
