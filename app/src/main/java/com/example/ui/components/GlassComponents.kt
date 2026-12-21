package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.model.LiquidGlassIntensity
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
    val intensity = LocalLiquidGlassIntensity.current
    val rimBoost = when (intensity) {
        LiquidGlassIntensity.LIGHT -> 0.78f
        LiquidGlassIntensity.BALANCED -> 1.0f
        LiquidGlassIntensity.STRONG -> 1.28f
    }
    val topFillBoost = when (intensity) {
        LiquidGlassIntensity.LIGHT -> 0.02f
        LiquidGlassIntensity.BALANCED -> 0.04f
        LiquidGlassIntensity.STRONG -> 0.075f
    }
    val rimBrush = remember(borderColor, rimBoost) {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = ((borderColor.alpha + 0.14f) * rimBoost).coerceAtMost(0.54f)),
                borderColor.copy(alpha = (borderColor.alpha * rimBoost).coerceAtMost(0.40f)),
                Color.White.copy(alpha = (0.05f * rimBoost).coerceAtMost(0.14f)),
                borderColor.copy(alpha = ((borderColor.alpha + 0.08f) * rimBoost).coerceAtMost(0.42f)),
            )
        )
    }
    val fillBrush = remember(backgroundColor, topFillBoost) {
        Brush.verticalGradient(
            colors = listOf(
                backgroundColor.copy(alpha = (backgroundColor.alpha + topFillBoost).coerceAtMost(0.32f)),
                backgroundColor,
            )
        )
    }
    val effectiveBorderWidth = if (intensity == LiquidGlassIntensity.STRONG) borderWidth * 1.1f else borderWidth

    val baseModifier = modifier
        .clip(shape)
        .background(brush = fillBrush)
        .border(effectiveBorderWidth, rimBrush, shape)

    val finalModifier = if (onClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        val pressed by interactionSource.collectIsPressedAsState()
        val scale by animateFloatAsState(
            targetValue = if (pressed) 0.985f else 1f,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "glass_card_press_scale",
        )
        baseModifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = Color.White.copy(alpha = 0.25f)),
                onClick = onClick,
            )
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
    val intensity = LocalLiquidGlassIntensity.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.91f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "glass_circle_press_scale",
    )

    // Outer container guarantees a 48.dp x 48.dp accessible touch target even when visual circle is smaller.
    Box(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clip(CircleShape)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = false, radius = 24.dp, color = Color.White.copy(alpha = 0.28f)),
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        val shouldUseLive = useLiveBackdrop &&
            intensity != LiquidGlassIntensity.LIGHT &&
            LocalLiquidGlassBackdrop.current != null

        if (shouldUseLive) {
            LiquidGlassPanel(
                modifier = Modifier.size(size),
                shape = CircleShape,
                cornerRadius = size / 2,
                blurRadius = 20.dp,
                tintColor = Color.White.copy(alpha = if (intensity == LiquidGlassIntensity.STRONG) 0.11f else 0.08f),
                refractionHeight = 10.dp,
                refractionAmount = 12.dp,
                content = {
                    Box(
                        modifier = Modifier.matchParentSize(),
                        contentAlignment = Alignment.Center,
                        content = content,
                    )
                },
            )
        } else {
            Surface(
                modifier = Modifier.size(size),
                shape = CircleShape,
                color = backgroundColor,
                border = BorderStroke(1.dp, borderColor),
            ) {
                Box(contentAlignment = Alignment.Center, content = content)
            }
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
    val pillContent: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .clip(shape)
                .background(Color.White.copy(alpha = 0.11f))
                .border(0.8.dp, SwaraGlassBorderBright, shape)
                .padding(horizontal = 9.dp, vertical = 4.dp),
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

    if (onClick != null) {
        Box(
            modifier = modifier
                .minimumInteractiveComponentSize()
                .clip(shape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            pillContent()
        }
    } else {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            pillContent()
        }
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
    val intensity = LocalLiquidGlassIntensity.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "glass_pill_press_scale",
    )
    val fillAlpha = when (intensity) {
        LiquidGlassIntensity.LIGHT -> 0.12f
        LiquidGlassIntensity.BALANCED -> 0.14f
        LiquidGlassIntensity.STRONG -> 0.18f
    }
    val borderAlpha = when (intensity) {
        LiquidGlassIntensity.LIGHT -> 0.20f
        LiquidGlassIntensity.BALANCED -> 0.24f
        LiquidGlassIntensity.STRONG -> 0.36f
    }

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = RoundedCornerShape(50),
        color = Color.White.copy(alpha = fillAlpha),
        border = BorderStroke(1.dp, Color.White.copy(alpha = borderAlpha)),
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
