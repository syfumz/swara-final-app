package com.example.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Native Compose + AGSL Liquid Glass Backdrop engine inspired by Kyant0/AndroidLiquidGlass.
 * - API 33+ (Android 13+): Real-time backdrop capture + Gaussian blur + AGSL curved lens refraction
 *   with subtle chromatic aberration, directional rim caustics, and vibrancy boost.
 * - API 31–32 (Android 12): Real-time backdrop capture + hardware Gaussian blur.
 * - API 24–30: Graceful frosted translucent glass fallback with specular rim highlights.
 */
class LiquidGlassBackdropState(
    val contentLayer: GraphicsLayer,
) {
    var contentOriginInWindow by mutableStateOf(Offset.Zero)
    val contentVersion = mutableLongStateOf(0L)

    fun invalidate() {
        contentVersion.longValue += 1L
    }
}

val LocalLiquidGlassBackdrop = compositionLocalOf<LiquidGlassBackdropState?> { null }

@Composable
fun rememberLiquidGlassBackdropState(): LiquidGlassBackdropState {
    val layer = rememberGraphicsLayer()
    return remember(layer) { LiquidGlassBackdropState(layer) }
}

/**
 * Notifies the Liquid Glass panels to resample whenever a LazyColumn scrolls.
 */
@Composable
fun BindLiquidGlassScroll(listState: LazyListState) {
    val backdrop = LocalLiquidGlassBackdrop.current ?: return
    LaunchedEffect(listState, backdrop) {
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }
            .distinctUntilChanged()
            .collect {
                backdrop.invalidate()
            }
    }
}

/**
 * Captures the background content container into `state.contentLayer` for sampling by
 * sibling `LiquidGlassPanel` overlays. Never place a panel consuming the same `state`
 * inside this modifier's subtree.
 */
fun Modifier.liquidGlassBackdropSource(state: LiquidGlassBackdropState): Modifier =
    this
        .onGloballyPositioned { coords ->
            state.contentOriginInWindow = coords.positionInWindow()
        }
        .drawWithContent {
            state.contentLayer.record {
                this@drawWithContent.drawContent()
            }
            drawLayer(state.contentLayer)
        }

@Composable
fun LiquidGlassPanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    cornerRadius: Dp = 24.dp,
    blurRadius: Dp = 26.dp,
    tintColor: Color = Color(0xFF121216).copy(alpha = 0.42f),
    refractionHeight: Dp = 14.dp,
    refractionAmount: Dp = 18.dp,
    borderWidth: Dp = 1.dp,
    chromaticAberration: Boolean = true,
    backdropState: LiquidGlassBackdropState? = LocalLiquidGlassBackdrop.current,
    content: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current
    val glassLayer = rememberGraphicsLayer()
    var panelOriginInWindow by remember { mutableStateOf(Offset.Zero) }
    var panelSizePx by remember { mutableStateOf(IntSize.Zero) }

    val blurPx = with(density) { blurRadius.toPx() }
    val cornerPx = with(density) { cornerRadius.toPx() }
    val refractionHeightPx = with(density) { refractionHeight.toPx() }
    val refractionAmountPx = with(density) { refractionAmount.toPx() }
    val borderPx = with(density) { borderWidth.toPx() }

    val lensShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(LIQUID_GLASS_AGSL_SHADER) }.getOrNull()
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                panelOriginInWindow = coords.positionInWindow()
                panelSizePx = coords.size
            }
            .clip(shape)
            .drawWithCache {
                val w = size.width
                val h = size.height
                val clampedCorner = cornerPx.coerceAtMost(minOf(w, h) * 0.5f)
                val borderStroke = Stroke(width = borderPx)
                val rimBrush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.48f),
                        Color.White.copy(alpha = 0.14f),
                        Color.White.copy(alpha = 0.06f),
                        Color.White.copy(alpha = 0.26f),
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(w, h),
                )
                val topSheenBrush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.16f),
                        Color.White.copy(alpha = 0.03f),
                        Color.Transparent,
                    ),
                    startY = 0f,
                    endY = h * 0.55f,
                )

                onDrawBehind {
                    val hasBackdrop = backdropState != null &&
                        panelSizePx.width > 0 &&
                        panelSizePx.height > 0 &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

                    if (hasBackdrop && backdropState != null) {
                        // Read contentVersion so scroll/image updates trigger fresh refraction sampling
                        @Suppress("UNUSED_EXPRESSION")
                        backdropState.contentVersion.longValue

                        val relX = panelOriginInWindow.x - backdropState.contentOriginInWindow.x
                        val relY = panelOriginInWindow.y - backdropState.contentOriginInWindow.y

                        glassLayer.renderEffect = createLiquidGlassRenderEffect(
                            width = w,
                            height = h,
                            blurPx = blurPx,
                            cornerRadiusPx = clampedCorner,
                            refractionHeightPx = refractionHeightPx,
                            refractionAmountPx = refractionAmountPx,
                            chromaticAberration = chromaticAberration,
                            shader = lensShader,
                        )

                        glassLayer.record(size = panelSizePx) {
                            translate(left = -relX, top = -relY) {
                                drawLayer(backdropState.contentLayer)
                            }
                        }
                        drawLayer(glassLayer)
                    } else {
                        drawRect(color = tintColor.copy(alpha = (tintColor.alpha + 0.36f).coerceAtMost(0.86f)))
                    }

                    if (hasBackdrop) {
                        drawRect(color = tintColor)
                    }
                    drawRect(brush = topSheenBrush)

                    drawRoundRect(
                        brush = rimBrush,
                        cornerRadius = CornerRadius(clampedCorner, clampedCorner),
                        size = Size(w, h),
                        style = borderStroke,
                    )
                }
            },
        content = content,
    )
}

private fun createLiquidGlassRenderEffect(
    width: Float,
    height: Float,
    blurPx: Float,
    cornerRadiusPx: Float,
    refractionHeightPx: Float,
    refractionAmountPx: Float,
    chromaticAberration: Boolean,
    shader: RuntimeShader?,
) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    val safeBlur = blurPx.coerceAtLeast(1f)
    val blurEffect = RenderEffect.createBlurEffect(safeBlur, safeBlur, Shader.TileMode.CLAMP)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null && width > 2f && height > 2f) {
        runCatching {
            configureLiquidLensShader(
                shader = shader,
                width = width,
                height = height,
                cornerRadiusPx = cornerRadiusPx,
                refractionHeightPx = refractionHeightPx,
                refractionAmountPx = refractionAmountPx,
                chromaticAberration = chromaticAberration,
            )
            val lensEffect = RenderEffect.createRuntimeShaderEffect(shader, "content")
            RenderEffect.createChainEffect(lensEffect, blurEffect).asComposeRenderEffect()
        }.getOrElse {
            blurEffect.asComposeRenderEffect()
        }
    } else {
        blurEffect.asComposeRenderEffect()
    }
} else {
    null
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun configureLiquidLensShader(
    shader: RuntimeShader,
    width: Float,
    height: Float,
    cornerRadiusPx: Float,
    refractionHeightPx: Float,
    refractionAmountPx: Float,
    chromaticAberration: Boolean,
) {
    shader.setFloatUniform("size", width, height)
    shader.setFloatUniform("cornerRadius", cornerRadiusPx)
    shader.setFloatUniform("refractionHeight", refractionHeightPx.coerceAtLeast(1f))
    shader.setFloatUniform("refractionAmount", refractionAmountPx.coerceAtLeast(0f))
    shader.setFloatUniform("chromatic", if (chromaticAberration) 1f else 0f)
}

/**
 * AGSL shader simulating rounded-rectangle liquid glass lens refraction,
 * subtle chromatic dispersion along curved edges, and color vibrancy boost.
 */
private const val LIQUID_GLASS_AGSL_SHADER = """
    uniform shader content;
    uniform float2 size;
    uniform float cornerRadius;
    uniform float refractionHeight;
    uniform float refractionAmount;
    uniform float chromatic;

    float sdRoundedRect(float2 p, float2 halfSize, float r) {
        float2 q = abs(p) - halfSize + float2(r);
        return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
    }

    float2 calcNormal(float2 p, float2 halfSize, float r) {
        float eps = 1.5;
        float dx = sdRoundedRect(p + float2(eps, 0.0), halfSize, r) - sdRoundedRect(p - float2(eps, 0.0), halfSize, r);
        float dy = sdRoundedRect(p + float2(0.0, eps), halfSize, r) - sdRoundedRect(p - float2(0.0, eps), halfSize, r);
        float2 g = float2(dx, dy);
        float len = max(length(g), 0.0001);
        return g / len;
    }

    half4 boostVibrancy(half4 col) {
        half luma = dot(col.rgb, half3(0.2126, 0.7152, 0.0722));
        half3 sat = mix(half3(luma), col.rgb, 1.32);
        return half4(clamp(sat, 0.0, 1.0), col.a);
    }

    half4 main(float2 fragCoord) {
        float2 halfSize = size * 0.5;
        float2 p = fragCoord - halfSize;
        float r = clamp(cornerRadius, 1.0, min(halfSize.x, halfSize.y));
        float dist = sdRoundedRect(p, halfSize, r);

        float band = max(refractionHeight, 1.0);
        float edge = clamp(1.0 - max(-dist, 0.0) / band, 0.0, 1.0);
        float curve = edge * edge * edge;

        float2 n = calcNormal(p, halfSize, r);
        float2 offset = -n * curve * refractionAmount;

        float2 maxCoord = max(size - float2(1.0), float2(1.0));
        float2 baseCoord = clamp(fragCoord + offset, float2(0.0), maxCoord);

        half4 result;
        if (chromatic > 0.5 && curve > 0.02) {
            float2 chromaShift = n * curve * 2.2;
            float2 rCoord = clamp(baseCoord + chromaShift, float2(0.0), maxCoord);
            float2 bCoord = clamp(baseCoord - chromaShift, float2(0.0), maxCoord);
            half4 cr = content.eval(rCoord);
            half4 cg = content.eval(baseCoord);
            half4 cb = content.eval(bCoord);
            result = half4(cr.r, cg.g, cb.b, cg.a);
        } else {
            result = content.eval(baseCoord);
        }

        result = boostVibrancy(result);

        // Directional top-left rim caustics
        float spec = clamp(-n.x * 0.55 - n.y * 0.75, 0.0, 1.0) * pow(edge, 3.0) * 0.22;
        float rimGlow = pow(edge, 5.0) * 0.12;
        result.rgb = clamp(result.rgb + half3(spec + rimGlow), 0.0, 1.0);

        return result;
    }
"""
