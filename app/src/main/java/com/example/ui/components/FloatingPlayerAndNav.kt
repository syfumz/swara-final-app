package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.model.StreamMetadata
import com.example.model.SwaraTrack
import com.example.ui.theme.SwaraTextPrimary
import com.example.ui.theme.SwaraTextSecondary
import com.example.ui.viewmodel.SwaraTab

@Composable
fun FloatingMiniPlayerAndNav(
    currentTrack: SwaraTrack?,
    streamMetadata: StreamMetadata?,
    isPlaying: Boolean,
    isLoading: Boolean,
    progressFraction: Float,
    activeTab: SwaraTab,
    onSelectTab: (SwaraTab) -> Unit,
    onOpenNowPlaying: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AnimatedVisibility(
            visible = currentTrack != null,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
        ) {
            if (currentTrack != null) {
                val miniShape = RoundedCornerShape(24.dp)
                LiquidGlassPanel(
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(18.dp, miniShape, spotColor = Color.Black.copy(alpha = 0.65f))
                        .clickable(onClick = onOpenNowPlaying)
                        .testTag("mini_player"),
                    shape = miniShape,
                    cornerRadius = 24.dp,
                    blurRadius = 26.dp,
                    tintColor = Color(0xFF141418).copy(alpha = 0.42f),
                    refractionHeight = 14.dp,
                    refractionAmount = 18.dp,
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AsyncImage(
                                model = currentTrack.thumbnailUrl,
                                contentDescription = currentTrack.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White.copy(alpha = 0.08f)),
                            )

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = currentTrack.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = SwaraTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val subtitle = buildString {
                                    append(currentTrack.artist)
                                    if (streamMetadata != null) {
                                        append(" • ${streamMetadata.badgeCodec}")
                                    }
                                }
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SwaraTextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            IconButton(
                                onClick = onTogglePlayPause,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("mini_player_play_pause"),
                            ) {
                                if (isLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                        color = SwaraTextPrimary,
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (isPlaying) "Pause" else "Play",
                                        tint = SwaraTextPrimary,
                                        modifier = Modifier.size(26.dp),
                                    )
                                }
                            }

                            IconButton(
                                onClick = onSkipNext,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("mini_player_next"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SkipNext,
                                    contentDescription = "Next",
                                    tint = SwaraTextPrimary,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        }

                        // Liquid glass progress hairline
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(Color.White.copy(alpha = 0.08f)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                                    .height(2.dp)
                                    .background(Color.White.copy(alpha = 0.9f)),
                            )
                        }
                    }
                }
            }
        }

        // Floating Real-Time Liquid Glass Navigation Pill
        val navShape = RoundedCornerShape(32.dp)
        LiquidGlassPanel(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(20.dp, navShape, spotColor = Color.Black.copy(alpha = 0.7f))
                .testTag("floating_bottom_nav"),
            shape = navShape,
            cornerRadius = 32.dp,
            blurRadius = 28.dp,
            tintColor = Color(0xFF101014).copy(alpha = 0.36f),
            refractionHeight = 16.dp,
            refractionAmount = 22.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NavPillItem(
                    label = "Home",
                    selected = activeTab == SwaraTab.HOME,
                    selectedIcon = Icons.Rounded.Home,
                    unselectedIcon = Icons.Outlined.Home,
                    onClick = { onSelectTab(SwaraTab.HOME) },
                    modifier = Modifier
                        .weight(if (activeTab == SwaraTab.HOME) 1.35f else 0.9f)
                        .testTag("nav_home"),
                )
                NavPillItem(
                    label = "Search",
                    selected = activeTab == SwaraTab.SEARCH,
                    selectedIcon = Icons.Rounded.Search,
                    unselectedIcon = Icons.Outlined.Search,
                    onClick = { onSelectTab(SwaraTab.SEARCH) },
                    modifier = Modifier
                        .weight(if (activeTab == SwaraTab.SEARCH) 1.35f else 0.9f)
                        .testTag("nav_search"),
                )
                NavPillItem(
                    label = "Library",
                    selected = activeTab == SwaraTab.LIBRARY,
                    selectedIcon = Icons.Rounded.LibraryMusic,
                    unselectedIcon = Icons.Outlined.LibraryMusic,
                    onClick = { onSelectTab(SwaraTab.LIBRARY) },
                    modifier = Modifier
                        .weight(if (activeTab == SwaraTab.LIBRARY) 1.35f else 0.9f)
                        .testTag("nav_library"),
                )
                NavPillItem(
                    label = "Profile",
                    selected = activeTab == SwaraTab.PROFILE,
                    selectedIcon = Icons.Rounded.Person,
                    unselectedIcon = Icons.Outlined.Person,
                    onClick = { onSelectTab(SwaraTab.PROFILE) },
                    modifier = Modifier
                        .weight(if (activeTab == SwaraTab.PROFILE) 1.35f else 0.9f)
                        .testTag("nav_profile"),
                )
            }
        }
    }
}

@Composable
private fun NavPillItem(
    label: String,
    selected: Boolean,
    selectedIcon: ImageVector,
    unselectedIcon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillShape = RoundedCornerShape(26.dp)
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(pillShape)
            .let {
                if (selected) {
                    it
                        .background(Color.White.copy(alpha = 0.16f))
                        .border(0.8.dp, Color.White.copy(alpha = 0.24f), pillShape)
                } else {
                    it
                }
            }
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = if (selected) selectedIcon else unselectedIcon,
                contentDescription = label,
                tint = if (selected) SwaraTextPrimary else SwaraTextSecondary,
                modifier = Modifier.size(21.dp),
            )
            if (selected) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = SwaraTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
