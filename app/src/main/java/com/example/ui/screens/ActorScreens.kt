package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.WorkOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.network.TmdbOttService
import com.example.ui.components.DmxEmptyState
import com.example.ui.components.DmxWaveformLoader
import com.example.ui.components.MovieGridItem
import com.example.ui.components.PrimeGlassCard
import com.example.ui.components.PrimeSectionHeader
import com.example.ui.theme.*
import com.example.ui.viewmodel.MovieViewModel

@Composable
fun AboutActorScreen(
    viewModel: MovieViewModel,
    onBack: () -> Unit,
    onOpenFullFilmography: () -> Unit
) {
    BackHandler { onBack() }

    val state = viewModel.actorUiState
    var bioExpanded by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
    ) {
        when (state) {
            is MovieViewModel.ActorUiState.Idle,
            is MovieViewModel.ActorUiState.Loading -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    ActorOverlayTopBar(
                        title = viewModel.selectedActorName ?: "Actor Profile",
                        onBack = onBack
                    )
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        DmxWaveformLoader(caption = "Loading actor bio & credits...")
                    }
                }
            }

            is MovieViewModel.ActorUiState.Error -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    ActorOverlayTopBar(
                        title = viewModel.selectedActorName ?: "Actor Profile",
                        onBack = onBack
                    )
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        DmxEmptyState(
                            title = "Actor Details Unavailable",
                            subtitle = state.message,
                            useMutedFace = true,
                            actionLabel = "Retry",
                            onAction = {
                                viewModel.openActorProfile(
                                    actorName = viewModel.selectedActorName ?: "",
                                    avatarHint = viewModel.selectedActorAvatarHint
                                )
                            }
                        )
                    }
                }
            }

            is MovieViewModel.ActorUiState.Success -> {
                val actor = state.profile
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 88.dp)
                ) {
                    // Hero Banner with Portrait
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(330.dp)
                        ) {
                            val backdropSource = actor.credits.firstOrNull { !it.backdrop.isNullOrBlank() }?.backdrop
                                ?: actor.profileUrl
                            if (backdropSource.isNotBlank()) {
                                AsyncImage(
                                    model = backdropSource,
                                    contentDescription = actor.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(
                                                Color.Black.copy(alpha = 0.55f),
                                                ObsidianDark.copy(alpha = 0.78f),
                                                ObsidianDark
                                            )
                                        )
                                    )
                            )

                            IconButton(
                                onClick = onBack,
                                modifier = Modifier
                                    .statusBarsPadding()
                                    .padding(16.dp)
                                    .align(Alignment.TopStart)
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.52f))
                                    .testTag("actor_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = Color.White
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
                                    modifier = Modifier.size(92.dp)
                                ) {
                                    if (actor.profileUrl.isNotBlank()) {
                                        AsyncImage(
                                            model = actor.profileUrl,
                                            contentDescription = actor.name,
                                            contentScale = ContentScale.Crop,
                                            placeholder = ColorPainter(Color(0xFF17252C)),
                                            error = ColorPainter(Color(0xFF17252C)),
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Filled.Person,
                                                contentDescription = actor.name,
                                                tint = TextSecondary,
                                                modifier = Modifier.size(40.dp)
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.width(16.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                                    ) {
                                        Text(
                                            text = actor.department,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = actor.name,
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = TextPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "${actor.credits.size} movies & shows credited",
                                        fontSize = 12.5.sp,
                                        color = TextSecondary
                                    )
                                }
                            }
                        }
                    }

                    // Bio Metadata Pills
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (actor.birthday.isNotBlank()) {
                                ActorMetaPill(icon = Icons.Filled.Cake, label = actor.birthday)
                            }
                            if (actor.placeOfBirth.isNotBlank()) {
                                ActorMetaPill(icon = Icons.Filled.Place, label = actor.placeOfBirth)
                            }
                            ActorMetaPill(
                                icon = Icons.Filled.Star,
                                label = "Popularity ${actor.popularity.toInt()}"
                            )
                        }
                    }

                    // Primary Pill CTA: Movies & Shows by Actor
                    if (actor.credits.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = onOpenFullFilmography,
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = Color.White
                                    ),
                                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("open_actor_filmography_button")
                                ) {
                                    Icon(Icons.Filled.Movie, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Movies & Shows (${actor.credits.size})",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                }
                            }
                        }
                    }

                    // Biography Card
                    item {
                        PrimeGlassCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .clickable { bioExpanded = !bioExpanded }
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Biography",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    )
                                    if (actor.biography.length > 220) {
                                        Text(
                                            text = if (bioExpanded) "Show less" else "Read more",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = actor.biography.ifBlank {
                                        "No extended biography is currently listed for ${actor.name}."
                                    },
                                    fontSize = 13.5.sp,
                                    lineHeight = 20.sp,
                                    color = TextSecondary,
                                    maxLines = if (bioExpanded) Int.MAX_VALUE else 5,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Photos Gallery
                    if (actor.galleryUrls.size > 1) {
                        item {
                            Spacer(modifier = Modifier.height(10.dp))
                            PrimeSectionHeader(title = "Photos")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(actor.galleryUrls) { photoUrl ->
                                    AsyncImage(
                                        model = photoUrl,
                                        contentDescription = "${actor.name} photo",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .width(104.dp)
                                            .height(148.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                    )
                                }
                            }
                        }
                    }

                    // Known For Credits Shelf
                    if (actor.credits.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(14.dp))
                            PrimeSectionHeader(
                                title = "Known For",
                                actionText = "View All",
                                onActionClick = onOpenFullFilmography
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(actor.credits.take(15), key = { "${it.id}_${it.isTvShow}" }) { title ->
                                    MovieGridItem(movie = title) {
                                        viewModel.closeActorProfile()
                                        viewModel.selectSubject(title)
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

@Composable
fun MoviesByActorScreen(
    viewModel: MovieViewModel,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val state = viewModel.actorUiState
    val actor = (state as? MovieViewModel.ActorUiState.Success)?.profile
    var mediaFilter by remember { mutableStateOf("All") } // All, Movies, Series
    var sortMode by remember { mutableStateOf("Popular") } // Popular, Newest, Top Rated

    val filteredCredits = remember(actor, mediaFilter, sortMode) {
        val base = actor?.credits ?: emptyList()
        val typed = when (mediaFilter) {
            "Movies" -> base.filter { !it.isTvShow }
            "Series" -> base.filter { it.isTvShow }
            else -> base
        }
        when (sortMode) {
            "Newest" -> typed.sortedByDescending { it.year?.toIntOrNull() ?: 0 }
            "Top Rated" -> typed.sortedByDescending { it.rating?.toDoubleOrNull() ?: 0.0 }
            else -> typed
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
    ) {
        ActorOverlayTopBar(
            title = if (actor != null) "${actor.name} • Filmography" else "Movies by Actor",
            onBack = onBack
        )

        // Filter & Sort Pill Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("All", "Movies", "Series").forEach { tab ->
                val selected = mediaFilter == tab
                FilterChip(
                    selected = selected,
                    onClick = { mediaFilter = tab },
                    label = { Text(tab, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp) },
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

            Spacer(modifier = Modifier.width(4.dp))

            listOf("Popular", "Newest", "Top Rated").forEach { mode ->
                val selected = sortMode == mode
                FilterChip(
                    selected = selected,
                    onClick = { sortMode = mode },
                    label = { Text(mode, fontWeight = FontWeight.Medium, fontSize = 12.sp) },
                    shape = CircleShape,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                        selectedLabelColor = MaterialTheme.colorScheme.primary,
                        containerColor = Color.Transparent,
                        labelColor = TextSecondary
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                )
            }
        }

        if (filteredCredits.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                DmxEmptyState(
                    title = "No matching credits",
                    subtitle = "Try switching between Movies, Series, or All",
                    useMutedFace = true
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 92.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filteredCredits, key = { "${it.id}_${it.isTvShow}" }) { title ->
                    MovieGridItem(movie = title, modifier = Modifier.fillMaxWidth()) {
                        viewModel.closeActorProfile()
                        viewModel.selectSubject(title)
                    }
                }
            }
        }
    }
}

@Composable
private fun ActorOverlayTopBar(
    title: String,
    onBack: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f))
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = TextPrimary
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = title,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun ActorMetaPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                fontSize = 12.sp,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
