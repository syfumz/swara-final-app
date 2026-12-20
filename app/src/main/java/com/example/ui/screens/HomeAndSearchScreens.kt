package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
    val shape = RoundedCornerShape(28.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.08f))
            .border(1.dp, SwaraGlassBorderBright, shape)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = "Search",
            tint = SwaraTextSecondary,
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
                    .testTag("instant_search_input"),
            )
        }
        if (query.isNotEmpty()) {
            IconButton(
                onClick = { onQueryChange("") },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(36.dp)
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
    ) {
        // Hero + Header + Instant Search Bar
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .let {
                        if (searchQuery.isBlank() && spotlightTrack != null) it.height(370.dp)
                        else it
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
                        .fillMaxWidth()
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
                                    fontWeight = FontWeight.Bold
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
                        Spacer(modifier = Modifier.height(52.dp))
                        Text(
                            text = "Listen again • ${spotlightTrack.artist}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SwaraTextPrimary.copy(alpha = 0.85f),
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
                item {
                    SectionHeader(
                        title = "Recently played",
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(recentlyPlayed, key = { "recent_${it.videoUrl}" }) { track ->
                            RecentSquareCard(
                                track = track,
                                isCurrentTrack = currentTrack?.videoUrl == track.videoUrl,
                                onClick = { onPlayTrack(track, recentlyPlayed) },
                            )
                        }
                    }
                }
            }

            // Most Played Shelf if user has history
            if (mostPlayed.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Most played",
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 10.dp),
                    )
                }
                items(mostPlayed.take(5), key = { "most_${it.videoUrl}" }) { track ->
                    SwaraTrackRow(
                        track = track,
                        isCurrentTrack = currentTrack?.videoUrl == track.videoUrl,
                        isLiked = likedUrls.contains(track.videoUrl),
                        onClick = { onPlayTrack(track, mostPlayed) },
                        onToggleLike = { onToggleLike(track) },
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 5.dp),
                    )
                }
            }

            // Quick Picks / Discovery Feed
            item {
                SectionHeader(
                    title = "Quick picks",
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 10.dp),
                )
            }

            when {
                isDiscoverLoading && discoverTracks.isEmpty() -> {
                    item {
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
                    item {
                        EmptyOrErrorCard(
                            title = "Could not load tracks",
                            subtitle = discoverError,
                            actionLabel = "Retry",
                            onAction = onRetryDiscovery,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        )
                    }
                }
                else -> {
                    items(discoverTracks, key = { "discover_${it.videoUrl}" }) { track ->
                        SwaraTrackRow(
                            track = track,
                            isCurrentTrack = currentTrack?.videoUrl == track.videoUrl,
                            isLiked = likedUrls.contains(track.videoUrl),
                            onClick = { onPlayTrack(track, discoverTracks) },
                            onToggleLike = { onToggleLike(track) },
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 5.dp),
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
    ) {
        item {
            Column(
                modifier = Modifier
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
            item {
                SectionHeader(
                    title = "Explore moods & artists",
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(QuickGenreQueries) { suggestion ->
                        GlassPillButton(
                            text = suggestion,
                            onClick = {
                                onSearchQueryChange(suggestion)
                                onSearchSubmit()
                            },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(28.dp))
                EmptyOrErrorCard(
                    title = "Stream high-quality Opus audio",
                    subtitle = "Type any song, artist, or YouTube track above. Your history and favorites sync automatically.",
                    icon = Icons.Rounded.Headphones,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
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
    userName: String = "Swara Listener",
    userEmail: String? = null,
    userPhotoUrl: String? = null,
    isYouTubeSignedIn: Boolean = false,
    isSyncingCloud: Boolean = false,
    onOpenYouTubeSignIn: () -> Unit = {},
    onSignOutYouTube: () -> Unit = {},
    onSignOutGoogle: () -> Unit = {},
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
    ) {
        item {
            Text(
                text = "Library",
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = SwaraTextPrimary,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Spacer(modifier = Modifier.height(14.dp))
        }

        item {
            AccountSyncCard(
                userName = userName,
                userEmail = userEmail,
                userPhotoUrl = userPhotoUrl,
                isYouTubeSignedIn = isYouTubeSignedIn,
                isSyncingCloud = isSyncingCloud,
                onOpenYouTubeSignIn = onOpenYouTubeSignIn,
                onSignOutYouTube = onSignOutYouTube,
                onSignOutGoogle = onSignOutGoogle,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            Spacer(modifier = Modifier.height(14.dp))
        }

        item {
            SectionHeader(
                title = "Liked songs (${likedTracks.size})",
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }

        if (likedTracks.isEmpty()) {
            item {
                EmptyOrErrorCard(
                    title = "No liked songs yet",
                    subtitle = "Tap the heart icon on any song while listening to save it here.",
                    icon = Icons.Rounded.Favorite,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
        } else {
            items(likedTracks, key = { "liked_${it.videoUrl}" }) { track ->
                SwaraTrackRow(
                    track = track,
                    isCurrentTrack = currentTrack?.videoUrl == track.videoUrl,
                    isLiked = likedUrls.contains(track.videoUrl),
                    onClick = { onPlayTrack(track, likedTracks) },
                    onToggleLike = { onToggleLike(track) },
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 5.dp),
                )
            }
        }

        item {
            Spacer(modifier = Modifier.height(16.dp))
            SectionHeader(
                title = "Listening history",
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }

        if (recentlyPlayed.isEmpty()) {
            item {
                EmptyOrErrorCard(
                    title = "History is empty",
                    subtitle = "Tracks you play will appear here for quick replay.",
                    icon = Icons.Rounded.History,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
        } else {
            items(recentlyPlayed, key = { "history_${it.videoUrl}" }) { track ->
                SwaraTrackRow(
                    track = track,
                    isCurrentTrack = currentTrack?.videoUrl == track.videoUrl,
                    isLiked = likedUrls.contains(track.videoUrl),
                    onClick = { onPlayTrack(track, recentlyPlayed) },
                    onToggleLike = { onToggleLike(track) },
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 5.dp),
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
            item {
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
            item {
                EmptyOrErrorCard(
                    title = "Search failed",
                    subtitle = searchError,
                    actionLabel = "Retry",
                    onAction = onRetry,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
            }
        }
        searchResults.isEmpty() -> {
            item {
                EmptyOrErrorCard(
                    title = "No matching tracks",
                    subtitle = "Try another song title or artist name.",
                    icon = Icons.Rounded.Search,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
            }
        }
        else -> {
            items(searchResults, key = { "search_${it.videoUrl}" }) { track ->
                SwaraTrackRow(
                    track = track,
                    isCurrentTrack = currentTrack?.videoUrl == track.videoUrl,
                    isLiked = likedUrls.contains(track.videoUrl),
                    onClick = { onPlayTrack(track, searchResults) },
                    onToggleLike = { onToggleLike(track) },
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 5.dp),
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

@Composable
private fun AccountSyncCard(
    userName: String,
    userEmail: String?,
    userPhotoUrl: String?,
    isYouTubeSignedIn: Boolean,
    isSyncingCloud: Boolean,
    onOpenYouTubeSignIn: () -> Unit,
    onSignOutYouTube: () -> Unit,
    onSignOutGoogle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LiquidGlassCard(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        backgroundColor = SwaraGlassSurface,
        borderColor = SwaraGlassBorderBright,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!userPhotoUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = userPhotoUrl,
                        contentDescription = userName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccountCircle,
                            contentDescription = null,
                            tint = SwaraTextPrimary,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = userName.ifBlank { "Swara Listener" },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = SwaraTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!userEmail.isNullOrBlank()) {
                        Text(
                            text = userEmail,
                            style = MaterialTheme.typography.bodySmall,
                            color = SwaraTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = if (isSyncingCloud) Icons.Rounded.CloudSync else Icons.Rounded.CloudDone,
                            contentDescription = null,
                            tint = SwaraTextPrimary.copy(alpha = 0.80f),
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = stringResource(
                                if (isSyncingCloud) R.string.account_syncing else R.string.account_synced
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = SwaraTextSecondary,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassPillButton(
                    text = if (isYouTubeSignedIn) "YouTube connected" else "Connect YouTube",
                    onClick = {
                        if (isYouTubeSignedIn) onSignOutYouTube() else onOpenYouTubeSignIn()
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = if (isYouTubeSignedIn) Color(0xFF4ADE80) else SwaraTextPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("library_yt_session_button"),
                )
                GlassPillButton(
                    text = stringResource(R.string.account_sign_out_google),
                    onClick = onSignOutGoogle,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = null,
                            tint = SwaraTextPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier.testTag("sign_out_google_button"),
                )
            }
        }
    }
}
