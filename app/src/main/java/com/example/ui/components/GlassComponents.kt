package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.SwaraGlassBorder
import com.example.ui.theme.SwaraGlassBorderBright
import com.example.ui.theme.SwaraGlassSurface
import com.example.ui.theme.SwaraGlassSurfaceHigh
import com.example.ui.theme.SwaraMonoFont
import com.example.ui.theme.SwaraTextPrimary
import java.util.Locale

@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    backgroundColor: Color = SwaraGlassSurface,
    borderColor: Color = SwaraGlassBorder,
    borderWidth: Dp = 1.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val rimBrush = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = (borderColor.alpha + 0.16f).coerceAtMost(0.42f)),
            borderColor,
            Color.White.copy(alpha = 0.05f),
            borderColor.copy(alpha = (borderColor.alpha + 0.08f).coerceAtMost(0.32f)),
        )
    )
    val baseModifier = modifier
        .clip(shape)
        .background(
            brush = Brush.verticalGradient(
                colors = listOf(
                    backgroundColor.copy(alpha = (backgroundColor.alpha + 0.04f).coerceAtMost(0.28f)),
                    backgroundColor,
                )
            )
        )
        .border(borderWidth, rimBrush, shape)

    val finalModifier = if (onClick != null) {
        baseModifier.clickable(onClick = onClick)
    } else {
        baseModifier
    }

    Box(modifier = finalModifier, content = content)
}

@Composable
fun GlassCircleButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    backgroundColor: Color = SwaraGlassSurfaceHigh,
    borderColor: Color = SwaraGlassBorder,
    useLiveBackdrop: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    if (useLiveBackdrop && LocalLiquidGlassBackdrop.current != null) {
        LiquidGlassPanel(
            modifier = modifier
                .minimumInteractiveComponentSize()
                .size(size)
                .clickable(onClick = onClick),
            shape = CircleShape,
            cornerRadius = size / 2,
            blurRadius = 20.dp,
            tintColor = Color.White.copy(alpha = 0.08f),
            refractionHeight = 10.dp,
            refractionAmount = 12.dp,
            content = {
                Box(contentAlignment = Alignment.Center, content = content)
            },
        )
    } else {
        Surface(
            onClick = onClick,
            modifier = modifier
                .minimumInteractiveComponentSize()
                .size(size),
            shape = CircleShape,
            color = backgroundColor,
            border = BorderStroke(1.dp, borderColor),
        ) {
            Box(contentAlignment = Alignment.Center, content = content)
        }
    }
}

@Composable
fun CodecBadgePill(
    label: String,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(50)
    val base = modifier
        .clip(shape)
        .background(Color.White.copy(alpha = 0.11f))
        .border(0.8.dp, SwaraGlassBorderBright, shape)
        .let { if (onClick != null) it.clickable(onClick = onClick) else it }
        .padding(horizontal = 9.dp, vertical = 4.dp)

    Row(
        modifier = base,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = SwaraMonoFont,
                fontWeight = FontWeight.Medium,
            ),
            color = SwaraTextPrimary.copy(alpha = 0.94f),
            maxLines = 1,
        )
    }
}

@Composable
fun GlassPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
) {
    Surface(
        onClick = onClick,
        modifier = modifier.minimumInteractiveComponentSize(),
        shape = RoundedCornerShape(50),
        color = Color.White.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
    ) {
        Row(
            modifier = Modifier.padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                leadingIcon()
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = SwaraTextPrimary,
            )
        }
    }
}

fun formatDurationMs(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

fun formatDurationSeconds(seconds: Long): String = formatDurationMs(seconds * 1000L)
