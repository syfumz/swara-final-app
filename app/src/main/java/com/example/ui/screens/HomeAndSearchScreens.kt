package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.SwaraTrack
import com.example.ui.components.BindLiquidGlassScroll
import com.example.ui.components.GlassPillButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.RecentSquareCard
import com.example.ui.components.SwaraTrackRow
import com.example.ui.theme.SwaraBackground
import com.example.ui.theme.SwaraGlassBorder
import com.example.ui.theme.SwaraGlassBorderBright
import com.example.ui.theme.SwaraGlassSurface
import com.example.ui.theme.SwaraTextMuted
import com.example.ui.theme.SwaraTextPrimary
import com.example.ui.theme.SwaraTextSecondary

private val QuickGenreQueries = listOf(
    "Frank Ocean",
    "Lo-Fi Beats",
    "Indonesian Indie",
    "City Pop",
    "Jazz Chill",
    "Synthwave",
)

@Composable
fun SwaraInstantSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(28.dp)
    val borderColor by animateColorAsState(
        targetValue = if (isFocused) Color.White.copy(alpha = 0.52f) else SwaraGlassBorderBright,
        animationSpec = tween(durationMillis = 180),
        label = "search_bar_border",
    )
    val bgColor by animateColorAsState(
        targetValue = if (isFocused) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.08f),
        animationSpec = tween(durationMillis = 180),
        label = "search_bar_bg",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(bgColor)
            .border(1.dp, borderColor, shape)
            .padding(start = 16.dp, end = if (query.isNotEmpty()) 4.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = "Search",
            tint = if (isFocused) SwaraTextPrimary else SwaraTextSecondary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (query.isEmpty()) {
                Text(
                    text = "Search songs, artists, or albums...",
                    style = MaterialTheme.typography.bodyLarge,
                    color = SwaraTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = SwaraTextPrimary),
                cursorBrush = SolidColor(SwaraTextPrimary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        focusManager.clearFocus()
                        onSubmit()
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { isFocused = it.isFocused }
                    .testTag("instant_search_input"),
            )
        }
        if (query.isNotEmpty()) {
            IconButton(
                onClick = { onQueryChange("") },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("clear_search_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Clear search",
                    tint = SwaraTextSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
fun HomeScreen(
    searchQuery: String,
    searchResults: List<SwaraTrack>,
    isSearching: Boolean,
    searchError: String?,
    discoverTracks: List<SwaraTrack>,
    isDiscoverLoading: Boolean,
    discoverError: String?,
    recentlyPlayed: List<SwaraTrack>,
    mostPlayed: List<SwaraTrack>,
    currentTrack: SwaraTrack?,
    likedUrls: Set<String>,
    onSearchQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onRetryDiscovery: () -> Unit,
    onPlayTrack: (SwaraTrack, List<SwaraTrack>) -> Unit,
    onToggleLike: (SwaraTrack) -> Unit,
    bottomInsetPadding: Int,
) {
    val spotlightTrack = recentlyPlayed.firstOrNull() ?: discoverTracks.firstOrNull()
    val listState = rememberLazyListState()
    BindLiquidGlassScroll(listState)

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(SwaraBackground)
            .testTag("home_screen"),
        contentPadding = PaddingValues(bottom = bottomInsetPadding.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Hero + Header + Instant Search Bar
        item(key = "home_hero", contentType = "hero") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .let {
                        if (searchQuery.isBlank() && spotlightTrack != null) {
                            it.heightIn(min = 344.dp)
                        } else {
                            it
                        }
                    },
            ) {
                if (searchQuery.isBlank() && spotlightTrack != null && spotlightTrack.thumbnailUrl.isNotBlank()) {
                    AsyncImage(
                        model = spotlightTrack.thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0x990D0D10),
                                        Color(0x550D0D10),
                                        Color(0xCC0D0D10),
                                        SwaraBackground,
                                    )
                                )
                            ),
                    )
                }

                Column(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Brand Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.swara_brand_mark),
                                contentDescription = "Swara Logo",
                                modifier = Modifier.size(32.dp),
                            )
                            Text(
                                text = "Swara",
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = SwaraTextPrimary,
                            )
                        }
                    }

                    // Instant Search Bar right at the top
                    SwaraInstantSearchBar(
                        query = searchQuery,
                        onQueryChange = onSearchQueryChange,
                        onSubmit = onSearchSubmit,
                    )

                    if (searchQuery.isBlank() && spotlightTrack != null) {
                        Spacer(modifier = Modifier.height(40.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Listen again • ${spotlightTrack.artist}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SwaraTextPrimary.copy(alpha = 0.86f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = spotlightTrack.title,
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = SwaraTextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        GlassPillButton(
                            text = "Play",
                            onClick = {
                                val queue = if (recentlyPlayed.isNotEmpty()) recentlyPlayed else discoverTracks
                                onPlayTrack(spotlightTrack, queue)
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = SwaraTextPrimary,
                                    modifier = Modifier.size(20.dp),
                                )
                            },
                            modifier = Modifier.testTag("hero_play_button"),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                }
            }
        }

        if (searchQuery.isNotBlank()) {
            // Instant Search Results on Home
            SearchResultSection(
                isSearching = isSearching,
                searchError = searchError,
                searchResults = searchResults,
                currentTrack = currentTrack,
                likedUrls = likedUrls,
                onRetry = onSearchSubmit,
                onPlayTrack = onPlayTrack,
                onToggleLike = onToggleLike,
            )
        } else {
            // Recently Played Horizontal Shelf
            if (recentlyPlayed.isNotEmpty()) {
                item(key = "home_recent_shelf", contentType = "shelf") {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .fillMaxWidth(),
                    ) {
                        SectionHeader(
                            title = "Recently played",
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items(
                                items = recentlyPlayed,
                                key = { "recent_${it.videoUrl}" },
                                contentType = { "recent_card" },
                            ) { track ->
                                RecentSquareCard(
                                    track = track,
                                    isCurrentTrack = currentTrack?.videoUrl == track.videoUrl,
                                    onClick = { onPlayTrack(track, recentlyPlayed) },
                                )
                            }
                        }
                    }
                }
            }

            // Most Played Shelf if user has history
            if (mostPlayed.isNotEmpty()) {
                item(key = "home_most_header", contentType = "header") {
                    SectionHeader(
                        title = "Most played",
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 10.dp),
                    )
                }
                items(
                    items = mostPlayed.take(5),
                    key = { "most_${it.videoUrl}" },
                    contentType = { "track_row" },
                ) { track ->
                    SwaraTrackRow(
                        track = track,
                        isCurrentTrack = currentTrack?.videoUrl == track.videoUrl,
                        isLiked = likedUrls.contains(track.videoUrl),
                        onClick = { onPlayTrack(track, mostPlayed) },
                        onToggleLike = { onToggleLike(track) },
                        modifier = Modifier
                            .animateItem()
                            .widthIn(max = 600.dp)
                            .padding(horizontal = 20.dp, vertical = 5.dp),
                    )
                }
            }

            // Quick Picks / Discovery Feed
            item(key = "home_picks_header", contentType = "header") {
                SectionHeader(
                    title = "Quick picks",
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 10.dp),
                )
            }

            when {
                isDiscoverLoading && discoverTracks.isEmpty() -> {
                    item(key = "home_loading", contentType = "status") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 40.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(color = SwaraTextPrimary, strokeWidth = 2.5.dp)
                        }
                    }
                }
                discoverError != null && discoverTracks.isEmpty() -> {
                    item(key = "home_error", contentType = "status") {
                        EmptyOrErrorCard(
                            title = "Could not load tracks",
                            subtitle = discoverError,
                            actionLabel = "Retry",
                            onAction = onRetryDiscovery,
                            modifier = Modifier
                                .widthIn(max = 600.dp)
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                        )
                    }
                }
                else -> {
                    items(
                        items = discoverTracks,
                        key = { "discover_${it.videoUrl}" },
                        contentType = { "track_row" },
                    ) { track ->
                        SwaraTrackRow(
                            track = track,
                            isCurrentTrack = currentTrack?.videoUrl == track.videoUrl,
                            isLiked = likedUrls.contains(track.videoUrl),
                            onClick = { onPlayTrack(track, discoverTracks) },
                            onToggleLike = { onToggleLike(track) },
                            modifier = Modifier
                                .animateItem()
                                .widthIn(max = 600.dp)
                                .padding(horizontal = 20.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SearchScreen(
    searchQuery: String,
    searchResults: List<SwaraTrack>,
    isSearching: Boolean,
    searchError: String?,
    currentTrack: SwaraTrack?,
    likedUrls: Set<String>,
    onSearchQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onPlayTrack: (SwaraTrack, List<SwaraTrack>) -> Unit,
    onToggleLike: (SwaraTrack) -> Unit,
    bottomInsetPadding: Int,
) {
    val listState = rememberLazyListState()
    BindLiquidGlassScroll(listState)

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(SwaraBackground)
            .statusBarsPadding()
            .testTag("search_screen"),
        contentPadding = PaddingValues(top = 16.dp, bottom = bottomInsetPadding.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item(key = "search_header", contentType = "header") {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = "Search",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = SwaraTextPrimary,
                )
                SwaraInstantSearchBar(
                    query = searchQuery,
                    onQueryChange = onSearchQueryChange,
                    onSubmit = onSearchSubmit,
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        if (searchQuery.isBlank()) {
            item(key = "search_suggestions", contentType = "suggestions") {
                Column(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth(),
                ) {
                    SectionHeader(
                        title = "Explore moods & artists",
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(QuickGenreQueries, key = { it }) { suggestion ->
                            GlassPillButton(
                                text = suggestion,
                                onClick = {
                                    onSearchQueryChange(suggestion)
                                    onSearchSubmit()
                                },
                                modifier = Modifier.testTag(
                                    "search_chip_${suggestion.lowercase().replace(' ', '_')}"
                                ),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                    EmptyOrErrorCard(
                        title = "Full-length music across providers",
                        subtitle = "Cari lagu dari YouTube, Audius & Internet Archive dalam satu daftar penuh — tanpa preview 30 detik.",
                        icon = Icons.Rounded.Headphones,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
            }
        } else {
            SearchResultSection(
                isSearching = isSearching,
                searchError = searchError,
                searchResults = searchResults,
                currentTrack = currentTrack,
                likedUrls = likedUrls,
                onRetry = onSearchSubmit,
                onPlayTrack = onPlayTrack,
                onToggleLike = onToggleLike,
            )
        }
    }
}

@Composable
fun LibraryScreen(
    likedTracks: List<SwaraTrack>,
    recentlyPlayed: List<SwaraTrack>,
    currentTrack: SwaraTrack?,
    likedUrls: Set<String>,
    onPlayTrack: (SwaraTrack, List<SwaraTrack>) -> Unit,
    onToggleLike: (SwaraTrack) -> Unit,
    bottomInsetPadding: Int,
) {
    val listState = rememberLazyListState()
    BindLiquidGlassScroll(listState)

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(SwaraBackground)
            .statusBarsPadding()
            .testTag("library_screen"),
        contentPadding = PaddingValues(top = 16.dp, bottom = bottomInsetPadding.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item(key = "library_title", contentType = "header") {
            Text(
                text = "Library",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = SwaraTextPrimary,
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            )
            Spacer(modifier = Modifier.height(14.dp))
        }

        item(key = "liked_header", contentType = "header") {
            SectionHeader(
                title = "Liked songs (${likedTracks.size})",
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }

        if (likedTracks.isEmpty()) {
            item(key = "liked_empty", contentType = "status") {
                EmptyOrErrorCard(
                    title = "Belum ada lagu favorit",
                    subtitle = "Ketuk ikon hati di lagu mana pun untuk menyimpannya di sini.",
                    icon = Icons.Rounded.Favorite,
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
        } else {
            items(
                items = likedTracks,
                key = { "liked_${it.videoUrl}" },
                contentType = { "track_row" },
            ) { track ->
                SwaraTrackRow(
                    track = track,
                    isCurrentTrack = currentTrack?.videoUrl == track.videoUrl,
                    isLiked = likedUrls.contains(track.videoUrl),
                    onClick = { onPlayTrack(track, likedTracks) },
                    onToggleLike = { onToggleLike(track) },
                    modifier = Modifier
                        .animateItem()
                        .widthIn(max = 600.dp)
                        .padding(horizontal = 20.dp, vertical = 5.dp),
                )
            }
        }

        item(key = "history_header", contentType = "header") {
            Spacer(modifier = Modifier.height(18.dp))
            SectionHeader(
                title = "Listening history",
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }

        if (recentlyPlayed.isEmpty()) {
            item(key = "history_empty", contentType = "status") {
                EmptyOrErrorCard(
                    title = "Riwayat masih kosong",
                    subtitle = "Lagu yang Anda putar akan muncul di sini agar mudah diputar ulang.",
                    icon = Icons.Rounded.History,
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
        } else {
            items(
                items = recentlyPlayed,
                key = { "history_${it.videoUrl}" },
                contentType = { "track_row" },
            ) { track ->
                SwaraTrackRow(
                    track = track,
                    isCurrentTrack = currentTrack?.videoUrl == track.videoUrl,
                    isLiked = likedUrls.contains(track.videoUrl),
                    onClick = { onPlayTrack(track, recentlyPlayed) },
                    onToggleLike = { onToggleLike(track) },
                    modifier = Modifier
                        .animateItem()
                        .widthIn(max = 600.dp)
                        .padding(horizontal = 20.dp, vertical = 5.dp),
                )
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.SearchResultSection(
    isSearching: Boolean,
    searchError: String?,
    searchResults: List<SwaraTrack>,
    currentTrack: SwaraTrack?,
    likedUrls: Set<String>,
    onRetry: () -> Unit,
    onPlayTrack: (SwaraTrack, List<SwaraTrack>) -> Unit,
    onToggleLike: (SwaraTrack) -> Unit,
) {
    when {
        isSearching -> {
            item(key = "search_loading", contentType = "status") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = SwaraTextPrimary, strokeWidth = 2.5.dp)
                }
            }
        }
        searchError != null -> {
            item(key = "search_error", contentType = "status") {
                EmptyOrErrorCard(
                    title = "Pencarian gagal",
                    subtitle = searchError,
                    actionLabel = "Retry",
                    onAction = onRetry,
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                )
            }
        }
        searchResults.isEmpty() -> {
            item(key = "search_empty", contentType = "status") {
                EmptyOrErrorCard(
                    title = "Lagu tidak ditemukan",
                    subtitle = "Coba judul lagu atau nama artis yang berbeda.",
                    icon = Icons.Rounded.Search,
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                )
            }
        }
        else -> {
            items(
                items = searchResults,
                key = { "search_${it.videoUrl}" },
                contentType = { "track_row" },
            ) { track ->
                SwaraTrackRow(
                    track = track,
                    isCurrentTrack = currentTrack?.videoUrl == track.videoUrl,
                    isLiked = likedUrls.contains(track.videoUrl),
                    onClick = { onPlayTrack(track, searchResults) },
                    onToggleLike = { onToggleLike(track) },
                    modifier = Modifier
                        .animateItem()
                        .widthIn(max = 600.dp)
                        .padding(horizontal = 20.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = SwaraTextPrimary,
        modifier = modifier,
    )
}

@Composable
private fun EmptyOrErrorCard(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Rounded.Refresh,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    LiquidGlassCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        backgroundColor = SwaraGlassSurface,
        borderColor = SwaraGlassBorder,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.09f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = SwaraTextPrimary,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = SwaraTextPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = SwaraTextSecondary,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(4.dp))
                GlassPillButton(
                    text = actionLabel,
                    onClick = onAction,
                )
            }
        }
    }
}
