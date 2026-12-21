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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import com.example.model.DownloadStatus
import com.example.model.DownloadedTrack
import com.example.model.LibrarySection
import com.example.model.SearchSourceFilter
import com.example.model.SwaraPlaylist
import com.example.model.SwaraTrack
import com.example.ui.components.BindLiquidGlassScroll
import com.example.ui.components.GlassPillButton
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.RecentSquareCard
import com.example.ui.components.SwaraTrackRow
import com.example.ui.theme.SwaraBackground
import com.example.ui.theme.SwaraForestAccent
import com.example.ui.theme.SwaraForestMuted
import com.example.ui.theme.SwaraGlassBorder
import com.example.ui.theme.SwaraGlassBorderBright
import com.example.ui.theme.SwaraGlassSurface
import com.example.ui.theme.SwaraSheetBackground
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
    searchSourceFilter: SearchSourceFilter = SearchSourceFilter.ALL,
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
    onSelectSourceFilter: (SearchSourceFilter) -> Unit = {},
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
                                        SwaraBackground.copy(alpha = 0.62f),
                                        SwaraBackground.copy(alpha = 0.34f),
                                        SwaraBackground.copy(alpha = 0.82f),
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
            item(key = "home_source_filters", contentType = "chips") {
                SourceFilterChipRow(
                    selectedFilter = searchSourceFilter,
                    onSelectFilter = onSelectSourceFilter,
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                )
            }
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
    searchSourceFilter: SearchSourceFilter = SearchSourceFilter.ALL,
    searchResults: List<SwaraTrack>,
    isSearching: Boolean,
    searchError: String?,
    currentTrack: SwaraTrack?,
    likedUrls: Set<String>,
    onSearchQueryChange: (String) -> Unit,
    onSelectSourceFilter: (SearchSourceFilter) -> Unit = {},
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
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Search",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = SwaraTextPrimary,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                SwaraInstantSearchBar(
                    query = searchQuery,
                    onQueryChange = onSearchQueryChange,
                    onSubmit = onSearchSubmit,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                SourceFilterChipRow(
                    selectedFilter = searchSourceFilter,
                    onSelectFilter = onSelectSourceFilter,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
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
                        subtitle = "Cari lagu dari Monochrome, YouTube Music, Audius, dan Musik Lokal dengan filter sumber di atas.",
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
    playlists: List<SwaraPlaylist>,
    localTracks: List<SwaraTrack>,
    hasAudioPermission: Boolean,
    downloads: List<DownloadedTrack>,
    downloadedUrls: Set<String>,
    selectedSection: LibrarySection,
    currentTrack: SwaraTrack?,
    likedUrls: Set<String>,
    onSelectSection: (LibrarySection) -> Unit,
    onPlayTrack: (SwaraTrack, List<SwaraTrack>) -> Unit,
    onToggleLike: (SwaraTrack) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onOpenPlaylist: (SwaraPlaylist) -> Unit,
    onRequestLocalPermission: () -> Unit,
    onRefreshLocalMusic: () -> Unit,
    onRetryDownload: (SwaraTrack) -> Unit,
    onDeleteDownload: (String) -> Unit,
    bottomInsetPadding: Int,
) {
    val listState = rememberLazyListState()
    BindLiquidGlassScroll(listState)
    var showCreateDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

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
            Row(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Library",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = SwaraTextPrimary,
                )
                if (selectedSection == LibrarySection.PLAYLISTS) {
                    GlassPillButton(
                        text = "Playlist baru",
                        onClick = { showCreateDialog = true },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = null,
                                tint = SwaraTextPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        modifier = Modifier.testTag("library_new_playlist_button"),
                    )
                } else if (selectedSection == LibrarySection.LOCAL && hasAudioPermission) {
                    IconButton(
                        onClick = onRefreshLocalMusic,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Pindai ulang musik lokal",
                            tint = SwaraTextPrimary,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        item(key = "library_filter_chips", contentType = "chips") {
            LazyRow(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(LibrarySection.entries, key = { it.name }) { section ->
                    val selected = section == selectedSection
                    Surface(
                        onClick = { onSelectSection(section) },
                        shape = RoundedCornerShape(50),
                        color = if (selected) SwaraForestAccent else Color.White.copy(alpha = 0.08f),
                        border = BorderStroke(
                            1.dp,
                            if (selected) SwaraForestAccent else SwaraGlassBorderBright,
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("library_tab_${section.name.lowercase()}"),
                    ) {
                        Text(
                            text = section.label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (selected) SwaraBackground else SwaraTextPrimary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        when (selectedSection) {
            LibrarySection.LIKED -> {
                item(key = "liked_header", contentType = "header") {
                    SectionHeader(
                        title = "Disukai (${likedTracks.size})",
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
                            isDownloaded = downloadedUrls.contains(track.videoUrl),
                            onClick = { onPlayTrack(track, likedTracks) },
                            onToggleLike = { onToggleLike(track) },
                            modifier = Modifier
                                .animateItem()
                                .widthIn(max = 600.dp)
                                .padding(horizontal = 20.dp, vertical = 5.dp),
                        )
                    }
                }
            }

            LibrarySection.PLAYLISTS -> {
                item(key = "playlists_header", contentType = "header") {
                    SectionHeader(
                        title = "Playlist (${playlists.size})",
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                }
                if (playlists.isEmpty()) {
                    item(key = "playlists_empty", contentType = "status") {
                        EmptyOrErrorCard(
                            title = "Belum ada playlist",
                            subtitle = "Buat playlist lokal untuk mengelompokkan lagu favorit Anda.",
                            icon = Icons.Rounded.LibraryMusic,
                            actionLabel = "Buat playlist",
                            onAction = { showCreateDialog = true },
                            modifier = Modifier
                                .widthIn(max = 600.dp)
                                .padding(horizontal = 20.dp, vertical = 6.dp),
                        )
                    }
                } else {
                    items(
                        items = playlists,
                        key = { "playlist_${it.id}" },
                        contentType = { "playlist_card" },
                    ) { playlist ->
                        LiquidGlassCard(
                            modifier = Modifier
                                .widthIn(max = 600.dp)
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 5.dp)
                                .testTag("playlist_card_${playlist.id}"),
                            shape = RoundedCornerShape(18.dp),
                            onClick = { onOpenPlaylist(playlist) },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(SwaraForestMuted),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    val cover = playlist.tracks.firstOrNull()?.thumbnailUrl.orEmpty()
                                    if (cover.isNotBlank()) {
                                        AsyncImage(
                                            model = cover,
                                            contentDescription = playlist.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.matchParentSize(),
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.LibraryMusic,
                                            contentDescription = null,
                                            tint = SwaraForestAccent,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = playlist.name,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = SwaraTextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${playlist.tracks.size} lagu • tersimpan di perangkat",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = SwaraTextSecondary,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Buka playlist",
                                    tint = SwaraForestAccent,
                                )
                            }
                        }
                    }
                }
            }

            LibrarySection.LOCAL -> {
                item(key = "local_header", contentType = "header") {
                    SectionHeader(
                        title = "Musik di perangkat (${localTracks.size})",
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                }
                if (!hasAudioPermission) {
                    item(key = "local_permission", contentType = "status") {
                        EmptyOrErrorCard(
                            title = "Akses musik lokal diperlukan",
                            subtitle = "Izinkan Swara membaca file audio di perangkat Anda melalui MediaStore.",
                            icon = Icons.Rounded.FolderOpen,
                            actionLabel = "Izinkan akses",
                            onAction = onRequestLocalPermission,
                            modifier = Modifier
                                .widthIn(max = 600.dp)
                                .padding(horizontal = 20.dp, vertical = 6.dp),
                        )
                    }
                } else if (localTracks.isEmpty()) {
                    item(key = "local_empty", contentType = "status") {
                        EmptyOrErrorCard(
                            title = "Tidak ada file musik ditemukan",
                            subtitle = "Simpan file audio di folder Music/Download lalu ketuk pindai ulang.",
                            icon = Icons.Rounded.FolderOpen,
                            actionLabel = "Pindai ulang",
                            onAction = onRefreshLocalMusic,
                            modifier = Modifier
                                .widthIn(max = 600.dp)
                                .padding(horizontal = 20.dp, vertical = 6.dp),
                        )
                    }
                } else {
                    items(
                        items = localTracks,
                        key = { "local_${it.videoUrl}" },
                        contentType = { "track_row" },
                    ) { track ->
                        SwaraTrackRow(
                            track = track,
                            isCurrentTrack = currentTrack?.videoUrl == track.videoUrl,
                            isLiked = likedUrls.contains(track.videoUrl),
                            onClick = { onPlayTrack(track, localTracks) },
                            onToggleLike = { onToggleLike(track) },
                            modifier = Modifier
                                .animateItem()
                                .widthIn(max = 600.dp)
                                .padding(horizontal = 20.dp, vertical = 5.dp),
                        )
                    }
                }
            }

            LibrarySection.DOWNLOADS -> {
                item(key = "downloads_header", contentType = "header") {
                    SectionHeader(
                        title = "Download offline (${downloads.size})",
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                }
                if (downloads.isEmpty()) {
                    item(key = "downloads_empty", contentType = "status") {
                        EmptyOrErrorCard(
                            title = "Belum ada lagu offline",
                            subtitle = "Unduh lagu sumber terbuka (Audius) dari menu titik tiga di Now Playing untuk diputar tanpa internet.",
                            icon = Icons.Rounded.Download,
                            modifier = Modifier
                                .widthIn(max = 600.dp)
                                .padding(horizontal = 20.dp, vertical = 6.dp),
                        )
                    }
                } else {
                    val completedQueue = downloads
                        .filter { it.status == DownloadStatus.COMPLETED }
                        .map { it.track }
                    items(
                        items = downloads,
                        key = { "dl_${it.track.videoUrl}" },
                        contentType = { "download_row" },
                    ) { item ->
                        LiquidGlassCard(
                            modifier = Modifier
                                .widthIn(max = 600.dp)
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 5.dp),
                            shape = RoundedCornerShape(18.dp),
                            onClick = {
                                if (item.status == DownloadStatus.COMPLETED) {
                                    onPlayTrack(item.track, completedQueue.ifEmpty { listOf(item.track) })
                                }
                            },
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    AsyncImage(
                                        model = item.track.thumbnailUrl,
                                        contentDescription = item.track.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color.White.copy(alpha = 0.08f)),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.track.title,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = SwaraTextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val sizeMb = item.fileSizeBytes / (1024f * 1024f)
                                        val statusText = when (item.status) {
                                            DownloadStatus.DOWNLOADING -> "Mengunduh ${item.progressPercent}%…"
                                            DownloadStatus.COMPLETED -> "Offline siap • %.1f MB".format(sizeMb)
                                            DownloadStatus.FAILED -> item.errorMessage ?: "Gagal mengunduh"
                                            DownloadStatus.IDLE -> "Menunggu…"
                                        }
                                        Text(
                                            text = statusText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (item.status == DownloadStatus.COMPLETED) {
                                                SwaraForestAccent
                                            } else {
                                                SwaraTextSecondary
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (item.status == DownloadStatus.FAILED) {
                                        IconButton(onClick = { onRetryDownload(item.track) }) {
                                            Icon(
                                                imageVector = Icons.Rounded.Refresh,
                                                contentDescription = "Coba unduh lagi",
                                                tint = SwaraForestAccent,
                                            )
                                        }
                                    }
                                    IconButton(onClick = { onDeleteDownload(item.track.videoUrl) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Hapus file offline",
                                            tint = SwaraTextMuted,
                                        )
                                    }
                                }
                                if (item.status == DownloadStatus.DOWNLOADING) {
                                    LinearProgressIndicator(
                                        progress = { (item.progressPercent / 100f).coerceIn(0f, 1f) },
                                        color = SwaraForestAccent,
                                        trackColor = Color.White.copy(alpha = 0.14f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(50)),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            LibrarySection.HISTORY -> {
                item(key = "history_header", contentType = "header") {
                    SectionHeader(
                        title = "Riwayat putar (${recentlyPlayed.size})",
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
                            isDownloaded = downloadedUrls.contains(track.videoUrl),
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
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = SwaraSheetBackground,
            title = { Text("Buat playlist baru", color = SwaraTextPrimary) },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    placeholder = { Text("Contoh: Favorit Malam") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SwaraForestAccent,
                        unfocusedBorderColor = SwaraGlassBorderBright,
                        focusedTextColor = SwaraTextPrimary,
                        unfocusedTextColor = SwaraTextPrimary,
                        cursorColor = SwaraForestAccent,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = newPlaylistName.trim()
                        if (trimmed.isNotEmpty()) {
                            onCreatePlaylist(trimmed)
                            newPlaylistName = ""
                        }
                        showCreateDialog = false
                    },
                ) {
                    Text("Buat", color = SwaraForestAccent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Batal", color = SwaraTextSecondary)
                }
            },
        )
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
private fun SourceFilterChipRow(
    selectedFilter: SearchSourceFilter,
    onSelectFilter: (SearchSourceFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(SearchSourceFilter.entries, key = { it.name }) { filter ->
            val selected = filter == selectedFilter
            Surface(
                onClick = { onSelectFilter(filter) },
                shape = RoundedCornerShape(50),
                color = if (selected) SwaraForestAccent else Color.White.copy(alpha = 0.08f),
                border = BorderStroke(
                    1.dp,
                    if (selected) SwaraForestAccent else SwaraGlassBorderBright,
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("search_filter_${filter.name.lowercase()}"),
            ) {
                Text(
                    text = filter.label,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = if (selected) SwaraBackground else SwaraTextPrimary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                )
            }
        }
    }
}

@Composable
private fun SourceFilterChipRow(
    selectedFilter: SearchSourceFilter,
    onSelectFilter: (SearchSourceFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(SearchSourceFilter.entries, key = { it.name }) { filter ->
            val selected = filter == selectedFilter
            Surface(
                onClick = { onSelectFilter(filter) },
                shape = RoundedCornerShape(50),
                color = if (selected) SwaraForestAccent else Color.White.copy(alpha = 0.08f),
                border = BorderStroke(
                    1.dp,
                    if (selected) SwaraForestAccent else SwaraGlassBorderBright,
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("search_filter_${filter.name.lowercase()}"),
            ) {
                Text(
                    text = filter.label,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = if (selected) SwaraBackground else SwaraTextPrimary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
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
