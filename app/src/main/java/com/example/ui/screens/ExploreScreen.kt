package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.model.MovieSubject
import com.example.data.network.OttPlatform
import com.example.data.network.TmdbOttService
import com.example.ui.components.DmxEmptyState
import com.example.ui.components.DmxWaveformLoader
import com.example.ui.components.MovieGridItem
import com.example.ui.components.PrimeSectionHeader
import com.example.ui.theme.*
import com.example.ui.viewmodel.MovieViewModel

@Composable
fun ExploreScreen(
    viewModel: MovieViewModel,
    onNavigateToLiveTv: () -> Unit = {}
) {
    val focusManager = LocalFocusManager.current
    val results by viewModel.searchResults.collectAsState()
    val suggestions by viewModel.searchSuggestions.collectAsState()
    var searchInput by remember { mutableStateOf(viewModel.searchQuery) }
    var isSearchSubmitted by remember { mutableStateOf(false) }

    var selectedType by remember { mutableStateOf("all") } // all, movies, series, anime
    var selectedGenre by remember { mutableStateOf(TmdbOttService.exploreGenres.first()) }
    var selectedOtt by remember { mutableStateOf<OttPlatform?>(null) }
    var exploreItems by remember { mutableStateOf<List<MovieSubject>>(emptyList()) }
    var isLoadingExplore by remember { mutableStateOf(false) }

    val searchListState = rememberLazyListState()

    LaunchedEffect(viewModel.customCountryIso) {
        viewModel.loadSearchSuggestions()
        viewModel.loadPopularActorsIfNeeded()
    }

    LaunchedEffect(selectedType, selectedGenre, selectedOtt) {
        if (!isSearchSubmitted) {
            isLoadingExplore = true
            exploreItems = TmdbOttService.discoverExploreCatalog(
                typeFilter = selectedType,
                genreId = selectedGenre.id,
                platform = selectedOtt,
                page = 1
            )
            isLoadingExplore = false
        }
    }

    val shouldLoadMore = remember {
        derivedStateOf {
            val totalItems = searchListState.layoutInfo.totalItemsCount
            val lastVisible = searchListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            totalItems > 0 && lastVisible >= totalItems - 4
        }
    }
    LaunchedEffect(shouldLoadMore.value) {
        if (shouldLoadMore.value && isSearchSubmitted && viewModel.canSearchLoadMore && !viewModel.isSearchLoadingMore) {
            viewModel.loadMoreSearchResults()
        }
    }

    BackHandler(enabled = searchInput.isNotEmpty() || isSearchSubmitted) {
        searchInput = ""
        isSearchSubmitted = false
        viewModel.searchMovies("")
        focusManager.clearFocus()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
            .statusBarsPadding()
    ) {
        // PrimeVision Header + Pill Search Bar
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Explore",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextPrimary
                )
                Surface(
                    onClick = onNavigateToLiveTv,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                    modifier = Modifier.testTag("search_live_tv_pill")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.LiveTv,
                            contentDescription = "Live TV",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Live TV",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = searchInput,
                onValueChange = {
                    searchInput = it
                    if (it.isBlank()) {
                        isSearchSubmitted = false
                        viewModel.searchMovies("")
                    } else {
                        viewModel.searchMovies(it)
                    }
                },
                placeholder = { Text("Search movies, series, actors...", color = TextSecondary, fontSize = 14.sp) },
                leadingIcon = {
                    IconButton(onClick = {
                        if (searchInput.isNotBlank()) {
                            isSearchSubmitted = true
                            viewModel.searchMovies(searchInput, immediate = true)
                            focusManager.clearFocus()
                        }
                    }) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = "Search",
                            tint = if (searchInput.isNotBlank()) CinematicRed else TextSecondary
                        )
                    }
                },
                trailingIcon = {
                    if (searchInput.isNotEmpty()) {
                        IconButton(onClick = {
                            searchInput = ""
                            isSearchSubmitted = false
                            viewModel.searchMovies("")
                        }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear", tint = TextSecondary)
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        if (searchInput.isNotBlank()) {
                            isSearchSubmitted = true
                            viewModel.searchMovies(searchInput, immediate = true)
                            focusManager.clearFocus()
                        }
                    }
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                ),
                shape = CircleShape,
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search_text_input")
            )
        }

        if (viewModel.isSearching) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                DmxWaveformLoader(caption = "Searching catalog...")
            }
        } else if (isSearchSubmitted && searchInput.isNotBlank()) {
            if (results.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    DmxEmptyState(
                        title = "No titles found",
                        subtitle = "No matches for \"$searchInput\" across the catalog",
                        useMutedFace = true
                    )
                }
            } else {
                LazyColumn(
                    state = searchListState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 100.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(results) { movie ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.86f))
                                .clickable {
                                    focusManager.clearFocus()
                                    viewModel.selectSubject(movie)
                                }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val searchThumb = remember(movie.poster) {
                                com.example.util.ImageOptimizer.getOptimalUrl(movie.poster, 180)
                            }
                            AsyncImage(
                                model = searchThumb,
                                contentDescription = movie.name,
                                contentScale = ContentScale.Crop,
                                placeholder = ColorPainter(Color(0xFF17252C)),
                                error = ColorPainter(Color(0xFF17252C)),
                                modifier = Modifier
                                    .size(width = 62.dp, height = 92.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = movie.name,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (movie.genres.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = movie.genres.joinToString(" • "),
                                        fontSize = 12.sp,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (!movie.rating.isNullOrBlank() && movie.rating != "Not available") {
                                        Icon(
                                            imageVector = Icons.Filled.Star,
                                            contentDescription = "Rating",
                                            tint = Color(0xFFF5C518),
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(movie.rating, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                        Spacer(modifier = Modifier.width(10.dp))
                                    }
                                    Text(movie.year ?: "", fontSize = 12.sp, color = TextSecondary)
                                    if (movie.isTvShow) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                        ) {
                                            Text(
                                                text = "SERIES",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (viewModel.isSearchLoadingMore) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                DmxWaveformLoader(caption = null, ringSize = 48.dp)
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                // Content Type Filter Pills
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val types = listOf("all" to "All", "movies" to "Movies", "series" to "Series", "anime" to "Anime")
                        items(types) { (key, label) ->
                            val selected = selectedType == key
                            FilterChip(
                                selected = selected,
                                onClick = { selectedType = key },
                                label = { Text(label, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp) },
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
                    }
                }

                // Genre Filter Pills
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(TmdbOttService.exploreGenres) { genre ->
                            val selected = selectedGenre.id == genre.id
                            FilterChip(
                                selected = selected,
                                onClick = { selectedGenre = genre },
                                label = { Text(genre.name, fontSize = 12.sp, fontWeight = FontWeight.Medium) },
                                shape = CircleShape,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                    selectedLabelColor = MaterialTheme.colorScheme.primary,
                                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
                                    labelColor = TextSecondary
                                ),
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                )
                            )
                        }
                    }
                }

                // Spotlight Actors Carousel (Navigates to About Actor Page)
                if (viewModel.popularActors.isNotEmpty()) {
                    item {
                        PrimeSectionHeader(title = "Spotlight Actors")
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(viewModel.popularActors, key = { it.personId }) { actor ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(82.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            viewModel.openActorProfile(
                                                actorName = actor.name,
                                                personId = actor.personId,
                                                avatarHint = actor.profileUrl
                                            )
                                        }
                                        .padding(vertical = 4.dp)
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                                        modifier = Modifier.size(66.dp)
                                    ) {
                                        AsyncImage(
                                            model = actor.profileUrl,
                                            contentDescription = actor.name,
                                            contentScale = ContentScale.Crop,
                                            placeholder = ColorPainter(Color(0xFF17252C)),
                                            error = ColorPainter(Color(0xFF17252C)),
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = actor.name,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                    if (actor.knownForTitle.isNotBlank()) {
                                        Text(
                                            text = actor.knownForTitle,
                                            fontSize = 10.sp,
                                            color = TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Filtered Explore Catalog Grid
                item {
                    PrimeSectionHeader(
                        title = "${selectedGenre.name} ${when (selectedType) {
                            "movies" -> "Movies"
                            "series" -> "Series"
                            "anime" -> "Anime"
                            else -> "Picks"
                        }}"
                    )
                }

                if (isLoadingExplore) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            DmxWaveformLoader(caption = "Curating picks...")
                        }
                    }
                } else if (exploreItems.isNotEmpty()) {
                    val rows = exploreItems.take(24).chunked(3)
                    items(rows) { rowItems ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowItems.forEach { movie ->
                                Box(modifier = Modifier.weight(1f)) {
                                    MovieGridItem(movie = movie, modifier = Modifier.fillMaxWidth()) {
                                        viewModel.selectSubject(movie)
                                    }
                                }
                            }
                            repeat(3 - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                // Trending Searches Pills
                if (suggestions.isNotEmpty()) {
                    item {
                        Spacer(modifier = Modifier.height(4.dp))
                        PrimeSectionHeader(title = "Trending Searches")
                    }
                    itemsIndexed(suggestions.take(10)) { index, suggestion ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.8f))
                                .clickable {
                                    searchInput = suggestion
                                    isSearchSubmitted = true
                                    viewModel.searchMovies(suggestion, immediate = true)
                                    focusManager.clearFocus()
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${index + 1}",
                                color = if (index < 3) MaterialTheme.colorScheme.primary else TextSecondary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                modifier = Modifier.width(28.dp)
                            )
                            Text(
                                text = suggestion,
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.Filled.TrendingUp,
                                contentDescription = "Trending",
                                tint = if (index < 3) MaterialTheme.colorScheme.primary else TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
