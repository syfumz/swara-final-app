package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.getValue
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
import com.example.model.LiquidGlassIntensity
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
    val intensity = LocalLiquidGlassIntensity.current
    val smoothProgress by animateFloatAsState(
        targetValue = progressFraction.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 240),
        label = "mini_player_progress",
    )

    val homeWeight by animateFloatAsState(
        targetValue = if (activeTab == SwaraTab.HOME) 1.42f else 0.90f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.85f),
        label = "nav_home_weight",
    )
    val searchWeight by animateFloatAsState(
        targetValue = if (activeTab == SwaraTab.SEARCH) 1.42f else 0.90f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.85f),
        label = "nav_search_weight",
    )
    val libraryWeight by animateFloatAsState(
        targetValue = if (activeTab == SwaraTab.LIBRARY) 1.42f else 0.90f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.85f),
        label = "nav_library_weight",
    )
    val profileWeight by animateFloatAsState(
        targetValue = if (activeTab == SwaraTab.PROFILE) 1.42f else 0.90f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.85f),
        label = "nav_profile_weight",
    )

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
            enter = fadeIn(tween(200)) + slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it / 2 },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(180)) { it / 2 },
        ) {
            if (currentTrack != null) {
                val miniShape = RoundedCornerShape(24.dp)
                val miniElevation = if (intensity == LiquidGlassIntensity.LIGHT) 10.dp else 18.dp
                LiquidGlassPanel(
                    modifier = Modifier
                        .widthIn(max = 560.dp)
                        .fillMaxWidth()
                        .shadow(miniElevation, miniShape, spotColor = Color.Black.copy(alpha = 0.65f))
                        .clickable(onClick = onOpenNowPlaying)
                        .testTag("mini_player"),
                    shape = miniShape,
                    cornerRadius = 24.dp,
                    blurRadius = 26.dp,
                    tintColor = Color(0xFF141418).copy(alpha = 0.44f),
                    refractionHeight = 14.dp,
                    refractionAmount = 18.dp,
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 6.dp, top = 9.dp, bottom = 9.dp),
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
                                    style = MaterialTheme.typography.bodySmall,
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
                                    AnimatedContent(
                                        targetState = isPlaying,
                                        transitionSpec = {
                                            (fadeIn(tween(120)) + scaleIn(initialScale = 0.78f)) togetherWith
                                                (fadeOut(tween(100)) + scaleOut(targetScale = 0.78f))
                                        },
                                        label = "mini_play_pause_icon",
                                    ) { playing ->
                                        Icon(
                                            imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = if (playing) "Pause" else "Play",
                                            tint = SwaraTextPrimary,
                                            modifier = Modifier.size(26.dp),
                                        )
                                    }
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
                                    .fillMaxWidth(smoothProgress)
                                    .height(2.dp)
                                    .background(Color.White.copy(alpha = 0.92f)),
                            )
                        }
                    }
                }
            }
        }

        // Floating Real-Time Liquid Glass Navigation Pill
        val navShape = RoundedCornerShape(32.dp)
        val navElevation = if (intensity == LiquidGlassIntensity.LIGHT) 12.dp else 20.dp
        LiquidGlassPanel(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .shadow(navElevation, navShape, spotColor = Color.Black.copy(alpha = 0.72f))
                .testTag("floating_bottom_nav"),
            shape = navShape,
            cornerRadius = 32.dp,
            blurRadius = 28.dp,
            tintColor = Color(0xFF101014).copy(alpha = 0.38f),
            refractionHeight = 16.dp,
            refractionAmount = 22.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NavPillItem(
                    label = "Home",
                    selected = activeTab == SwaraTab.HOME,
                    selectedIcon = Icons.Rounded.Home,
                    unselectedIcon = Icons.Outlined.Home,
                    onClick = { onSelectTab(SwaraTab.HOME) },
                    modifier = Modifier
                        .weight(homeWeight)
                        .testTag("nav_home"),
                )
                NavPillItem(
                    label = "Search",
                    selected = activeTab == SwaraTab.SEARCH,
                    selectedIcon = Icons.Rounded.Search,
                    unselectedIcon = Icons.Outlined.Search,
                    onClick = { onSelectTab(SwaraTab.SEARCH) },
                    modifier = Modifier
                        .weight(searchWeight)
                        .testTag("nav_search"),
                )
                NavPillItem(
                    label = "Library",
                    selected = activeTab == SwaraTab.LIBRARY,
                    selectedIcon = Icons.Rounded.LibraryMusic,
                    unselectedIcon = Icons.Outlined.LibraryMusic,
                    onClick = { onSelectTab(SwaraTab.LIBRARY) },
                    modifier = Modifier
                        .weight(libraryWeight)
                        .testTag("nav_library"),
                )
                NavPillItem(
                    label = "Profile",
                    selected = activeTab == SwaraTab.PROFILE,
                    selectedIcon = Icons.Rounded.Person,
                    unselectedIcon = Icons.Outlined.Person,
                    onClick = { onSelectTab(SwaraTab.PROFILE) },
                    modifier = Modifier
                        .weight(profileWeight)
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
    val bgColor by animateColorAsState(
        targetValue = if (selected) Color.White.copy(alpha = 0.16f) else Color.Transparent,
        animationSpec = tween(durationMillis = 180),
        label = "nav_pill_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) Color.White.copy(alpha = 0.25f) else Color.Transparent,
        animationSpec = tween(durationMillis = 180),
        label = "nav_pill_border",
    )
    val iconTint by animateColorAsState(
        targetValue = if (selected) SwaraTextPrimary else SwaraTextSecondary,
        animationSpec = tween(durationMillis = 160),
        label = "nav_pill_tint",
    )

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(pillShape)
            .background(bgColor)
            .border(0.8.dp, borderColor, pillShape)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = if (selected) selectedIcon else unselectedIcon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(21.dp),
            )
            AnimatedVisibility(
                visible = selected,
                enter = fadeIn(tween(150)) + expandHorizontally(spring(stiffness = Spring.StiffnessMediumLow)),
                exit = fadeOut(tween(100)) + shrinkHorizontally(tween(120)),
            ) {
                Row {
                    Spacer(modifier = Modifier.width(6.dp))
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
}
