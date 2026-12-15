package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.local.FavoriteEntity
import com.example.data.model.MovieSubject
import com.example.data.network.TmdbOttService
import com.example.ui.components.DmxEmptyState
import com.example.ui.components.MovieGridItem
import com.example.ui.components.PrimeSectionHeader
import com.example.ui.theme.*
import com.example.ui.viewmodel.MovieViewModel

@Composable
fun FavouritesScreen(
    viewModel: MovieViewModel,
    onBack: () -> Unit = {}
) {
    val favorites by viewModel.favoritesList.collectAsState()
    var selectedOttId by remember { mutableStateOf("all") }

    BackHandler { onBack() }

    LaunchedEffect(Unit) {
        viewModel.refreshWatchlist()
    }

    val filteredFavorites = remember(favorites, selectedOttId) {
        if (selectedOttId == "all") favorites
        else favorites.filter { fav ->
            when (selectedOttId) {
                "netflix" -> fav.id.contains("moviebox", true) || fav.id.contains("tmdb", true) || !fav.id.startsWith("anifam")
                "prime" -> !fav.isTvShow || fav.id.contains("moviebox", true)
                "hotstar" -> fav.id.contains("castle", true) || fav.id.contains("mxplayer", true)
                "appletv" -> (fav.rating?.toDoubleOrNull() ?: 0.0) >= 7.0
                "hbo" -> fav.isTvShow
                else -> true
            }
        }
    }

    fun toMovieSubject(fav: FavoriteEntity): MovieSubject {
        val subjectId = if (viewModel.isAniFam) {
            if (fav.id.startsWith("anifam_")) fav.id else "anifam_${fav.id}"
        } else {
            fav.id
        }
        return MovieSubject(
            id = subjectId,
            name = fav.name,
            poster = fav.poster,
            isTvShow = fav.isTvShow,
            rating = fav.rating,
            year = fav.year
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
            .statusBarsPadding()
    ) {
        // Centered PrimeVision Favourites Header
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f))
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = TextPrimary
                )
            }

            Text(
                text = "Favourites",
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                color = TextPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // OTT Platform Filter Pills Row (matching PrimeVision Favourites mockup)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                FilterChip(
                    selected = selectedOttId == "all",
                    onClick = { selectedOttId = "all" },
                    label = { Text("All (${favorites.size})", fontWeight = FontWeight.Bold) },
                    shape = CircleShape,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = Color.White,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                        labelColor = TextSecondary
                    ),
                    border = null
                )
            }
            items(TmdbOttService.movieBoxPlatforms.take(5), key = { it.id }) { platform ->
                val selected = selectedOttId == platform.id
                Surface(
                    onClick = { selectedOttId = if (selected) "all" else platform.id },
                    shape = CircleShape,
                    color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
                    border = BorderStroke(
                        1.dp,
                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                    )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Image(
                            painter = painterResource(id = platform.iconRes),
                            contentDescription = platform.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = platform.name,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) MaterialTheme.colorScheme.primary else TextPrimary
                        )
                    }
                }
            }
        }

        if (filteredFavorites.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                DmxEmptyState(
                    title = "No Favourites Saved",
                    subtitle = "Tap Watchlist on any movie or series to sync it across DMXplay+ Android and dmxplay.site",
                    useMutedFace = false
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(top = 10.dp, bottom = 105.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                // Swipeable Featured Favourite Showcase Card
                item {
                    val featured = filteredFavorites.take(6)
                    val pagerState = rememberPagerState(pageCount = { featured.size })
                    HorizontalPager(
                        state = pagerState,
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        pageSpacing = 14.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) { index ->
                        val fav = featured[index]
                        val subj = remember(fav) { toMovieSubject(fav) }
                        Card(
                            onClick = { viewModel.selectSubject(subj) },
                            shape = RoundedCornerShape(26.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(390.dp)
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                AsyncImage(
                                    model = com.example.util.ImageOptimizer.getOptimalUrl(fav.poster, 720),
                                    contentDescription = fav.name,
                                    contentScale = ContentScale.Crop,
                                    placeholder = ColorPainter(Color(0xFF17252C)),
                                    error = ColorPainter(Color(0xFF17252C)),
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(
                                                    Color.Transparent,
                                                    Color.Black.copy(alpha = 0.35f),
                                                    Color.Black.copy(alpha = 0.92f)
                                                )
                                            )
                                        )
                                )

                                // Remove button top right
                                IconButton(
                                    onClick = { viewModel.toggleFavorite(subj) },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(12.dp)
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.58f))
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.BookmarkRemove,
                                        contentDescription = "Remove from Favourites",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth()
                                        .padding(18.dp)
                                ) {
                                    Text(
                                        text = fav.name,
                                        fontSize = 21.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "${fav.year ?: "2025"} • ${if (fav.isTvShow) "Series" else "Movie"} • HD",
                                            fontSize = 12.sp,
                                            color = Color.White.copy(alpha = 0.8f)
                                        )
                                        if (!fav.rating.isNullOrBlank() && fav.rating != "0" && fav.rating != "0.0") {
                                            Surface(
                                                shape = CircleShape,
                                                color = Color(0xFFF5C518)
                                            ) {
                                                Text(
                                                    text = "★ ${fav.rating}",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = Color.Black,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Button(
                                        onClick = { viewModel.selectSubject(subj) },
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = Color.White
                                        ),
                                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 9.dp)
                                    ) {
                                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Play Now", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                // All Saved Titles Grid
                item {
                    PrimeSectionHeader(title = "All Saved (${filteredFavorites.size})")
                }

                val rows = filteredFavorites.chunked(3)
                items(rows) { rowItems ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEach { fav ->
                            val subj = remember(fav) { toMovieSubject(fav) }
                            Box(modifier = Modifier.weight(1f)) {
                                MovieGridItem(movie = subj, modifier = Modifier.fillMaxWidth()) {
                                    viewModel.selectSubject(subj)
                                }
                            }
                        }
                        repeat(3 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}
