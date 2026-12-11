package app.screenclock.ui.desk

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Procedural Starfield backdrop (inspired by CC0 motion-backgrounds).
 * Three parallax layers of gently drifting stars plus an occasional soft shooting star.
 */
@Composable
internal fun StarfieldBackdrop(animate: Boolean) {
    val phase = rememberLoopPhase(animate = animate, durationMillis = 28_000, label = "starfield")
    val stars = remember {
        // Deterministic pseudo-random stars so recompositions never jump.
        List(96) { i ->
            val seed1 = ((i * 73 + 19) % 97) / 97f
            val seed2 = ((i * 41 + 53) % 89) / 89f
            val layer = i % 3
            StarSpec(
                baseX = seed1,
                baseY = seed2,
                speed = when (layer) {
                    0 -> 0.12f
                    1 -> 0.25f
                    else -> 0.42f
                },
                radius = when (layer) {
                    0 -> 1.1f
                    1 -> 1.8f
                    else -> 2.6f
                },
                twinkleOffset = (i * 0.618f) % 1f,
                warm = i % 5 == 0,
            )
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.verticalGradient(
                listOf(Color(0xFF060913), Color(0xFF0B1224), Color(0xFF05070E)),
            ),
        )
        // Subtle milky-way diagonal band.
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x22496DA8), Color(0x0C233864), Color.Transparent),
                center = Offset(size.width * 0.55f, size.height * 0.42f),
                radius = maxOf(size.width, size.height) * 0.72f,
            ),
            center = Offset(size.width * 0.55f, size.height * 0.42f),
            radius = maxOf(size.width, size.height) * 0.72f,
        )
        for (s in stars) {
            val x = ((s.baseX + phase * s.speed) % 1f) * size.width
            val y = s.baseY * size.height
            val twinkle = 0.42f + 0.58f * (0.5f + 0.5f * sin((phase * 6f + s.twinkleOffset) * 2.0 * PI).toFloat())
            val tint = if (s.warm) Color(0xFFFCE3A8) else Color(0xFFC8E7FF)
            drawCircle(
                color = tint.copy(alpha = twinkle * 0.85f),
                radius = s.radius * (density / 2f).coerceAtLeast(0.8f),
                center = Offset(x, y),
            )
        }
        // Periodic shooting star during [0.18, 0.27] of each loop.
        if (animate && phase in 0.18f..0.27f) {
            val t = (phase - 0.18f) / 0.09f
            val head = Offset(size.width * (0.18f + t * 0.52f), size.height * (0.14f + t * 0.24f))
            val tail = Offset(head.x - size.width * 0.09f, head.y - size.height * 0.042f)
            val alpha = sin(t * PI).toFloat().coerceIn(0f, 1f)
            drawLine(
                brush = Brush.linearGradient(
                    colors = listOf(Color.Transparent, Color(0xFFFEE7B0).copy(alpha = alpha * 0.85f)),
                    start = tail,
                    end = head,
                ),
                start = tail,
                end = head,
                strokeWidth = 2.4f * (density / 2f).coerceAtLeast(1f),
                cap = StrokeCap.Round,
            )
        }
    }
}

private data class StarSpec(
    val baseX: Float,
    val baseY: Float,
    val speed: Float,
    val radius: Float,
    val twinkleOffset: Float,
    val warm: Boolean,
)

/**
 * Flowing translucent silk wave ribbons (inspired by CC0 CSS/SVG motion-backgrounds).
 */
@Composable
internal fun WavesBackdrop(animate: Boolean) {
    val phase = rememberLoopPhase(animate = animate, durationMillis = 18_000, label = "waves")
    Canvas(Modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.verticalGradient(
                listOf(Color(0xFF070D19), Color(0xFF0E1B30), Color(0xFF09101E)),
            ),
        )
        val layers = listOf(
            WaveLayer(yRatio = 0.56f, amp = 0.055f, freq = 1.6f, speed = 1f, top = Color(0x3664C8FF), bottom = Color(0x0610203A)),
            WaveLayer(yRatio = 0.64f, amp = 0.048f, freq = 2.1f, speed = -1f, top = Color(0x34F4C874), bottom = Color(0x08141E30)),
            WaveLayer(yRatio = 0.74f, amp = 0.042f, freq = 1.3f, speed = 2f, top = Color(0x389381FF), bottom = Color(0x0B090F1E)),
        )
        val steps = 40
        for (layer in layers) {
            val path = Path()
            val baseY = size.height * layer.yRatio
            val ampPx = size.height * layer.amp
            val shift = phase * layer.speed * 2.0 * PI
            path.moveTo(0f, size.height)
            for (i in 0..steps) {
                val u = i.toFloat() / steps
                val x = u * size.width
                val y = baseY +
                    sin(u * layer.freq * 2.0 * PI + shift).toFloat() * ampPx +
                    cos(u * layer.freq * 1.1 * PI - shift * 0.5).toFloat() * (ampPx * 0.45f)
                path.lineTo(x, y)
            }
            path.lineTo(size.width, size.height)
            path.close()
            drawPath(
                path = path,
                brush = Brush.verticalGradient(
                    colors = listOf(layer.top, layer.bottom),
                    startY = baseY - ampPx,
                    endY = size.height,
                ),
            )
        }
    }
}

private data class WaveLayer(
    val yRatio: Float,
    val amp: Float,
    val freq: Float,
    val speed: Float,
    val top: Color,
    val bottom: Color,
)

/**
 * Procedural Lo-Fi pixel art rainy night cityscape (inspired by CC0 320x180 pixel scenes).
 * Drawn natively on a crisp pixel grid — zero external assets, scales cleanly to portrait or landscape.
 */
@Composable
internal fun PixelRainBackdrop(animate: Boolean) {
    val phase = rememberLoopPhase(animate = animate, durationMillis = 9_000, label = "pixelRain")
    val buildings = remember {
        listOf(
            PixelBuilding(0.00f, 0.13f, 0.34f, Color(0xFF12182B), warmWindows = true),
            PixelBuilding(0.11f, 0.11f, 0.44f, Color(0xFF171E35), warmWindows = false),
            PixelBuilding(0.21f, 0.14f, 0.30f, Color(0xFF101627), warmWindows = true),
            PixelBuilding(0.34f, 0.12f, 0.48f, Color(0xFF1A223C), warmWindows = true),
            PixelBuilding(0.45f, 0.15f, 0.37f, Color(0xFF131A2F), warmWindows = false),
            PixelBuilding(0.58f, 0.12f, 0.52f, Color(0xFF19223B), warmWindows = true),
            PixelBuilding(0.69f, 0.14f, 0.35f, Color(0xFF11172A), warmWindows = true),
            PixelBuilding(0.82f, 0.18f, 0.43f, Color(0xFF161D33), warmWindows = false),
        )
    }
    val drops = remember {
        List(54) { i ->
            PixelDrop(
                x = ((i * 37 + 11) % 53) / 53f,
                offset = ((i * 29 + 7) % 47) / 47f,
                speed = 2f + (i % 3),
                len = 0.032f + (i % 3) * 0.012f,
            )
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val px = (minOf(size.width, size.height) / 90f).coerceAtLeast(3f)
        fun snap(v: Float): Float = floor(v / px) * px
        val horizonY = snap(size.height * 0.78f)

        // Night sky with subtle pixel bands.
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color(0xFF0A0D1E),
                0.55f to Color(0xFF171C3A),
                0.78f to Color(0xFF282446),
                1f to Color(0xFF0A0E1B),
            ),
        )

        // Soft pixel moon glow.
        val moonX = snap(size.width * 0.78f)
        val moonY = snap(size.height * 0.19f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x3AF7D996), Color.Transparent),
                center = Offset(moonX, moonY),
                radius = px * 16f,
            ),
            center = Offset(moonX, moonY),
            radius = px * 16f,
        )
        drawRect(
            color = Color(0xFFFCE6B4),
            topLeft = Offset(moonX - px * 2.5f, moonY - px * 2.5f),
            size = Size(px * 5f, px * 5f),
        )

        // City silhouette & twinkling pixel windows.
        for ((idx, b) in buildings.withIndex()) {
            val left = snap(b.x * size.width)
            val width = snap(b.w * size.width).coerceAtLeast(px * 4f)
            val height = snap(b.h * size.height)
            val top = horizonY - height
            drawRect(color = b.color, topLeft = Offset(left, top), size = Size(width, height))
            val cols = ((width / (px * 2.4f)).toInt()).coerceAtLeast(1)
            val rows = ((height / (px * 3.0f)).toInt()).coerceAtLeast(1)
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    val hash = (idx * 31 + r * 17 + c * 13) % 11
                    if (hash < 4) {
                        val pulse = 0.65f + 0.35f * sin((phase * 2f + hash * 0.25f) * 2.0 * PI).toFloat()
                        val winColor = if (b.warmWindows && hash != 3) Color(0xFFF6C667) else Color(0xFF7DD3FC)
                        drawRect(
                            color = winColor.copy(alpha = pulse * 0.85f),
                            topLeft = Offset(left + px * 0.8f + c * px * 2.2f, top + px * 1.1f + r * px * 2.8f),
                            size = Size(px * 1.1f, px * 1.4f),
                        )
                    }
                }
            }
        }

        // Wet street / water reflection below the horizon.
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF151932), Color(0xFF080B16)),
                startY = horizonY,
                endY = size.height,
            ),
            topLeft = Offset(0f, horizonY),
            size = Size(size.width, size.height - horizonY),
        )
        for (i in 0 until 12) {
            val rx = snap(((i * 0.085f + 0.03f) % 1f) * size.width)
            val ry = snap(horizonY + ((i % 4) + 1) * px * 2.2f)
            val shimmer = 0.25f + 0.25f * sin((phase * 4f + i * 0.5f) * 2.0 * PI).toFloat()
            drawRect(
                color = (if (i % 2 == 0) Color(0xFFF6C667) else Color(0xFF7DD3FC)).copy(alpha = shimmer),
                topLeft = Offset(rx, ry),
                size = Size(px * (3f + i % 3), px * 0.9f),
            )
        }

        // Slanted pixel rain streaks.
        for (d in drops) {
            val progress = (d.offset + phase * d.speed) % 1f
            val x = snap(d.x * size.width - progress * size.width * 0.06f)
            val y = snap(progress * size.height)
            val lenPx = d.len * size.height
            drawLine(
                color = Color(0x5CA9DCFF),
                start = Offset(x, y),
                end = Offset(x - lenPx * 0.16f, y + lenPx),
                strokeWidth = (px * 0.35f).coerceAtLeast(1.5f),
            )
        }
    }
}

private data class PixelBuilding(
    val x: Float,
    val w: Float,
    val h: Float,
    val color: Color,
    val warmWindows: Boolean,
)

private data class PixelDrop(
    val x: Float,
    val offset: Float,
    val speed: Float,
    val len: Float,
)

/**
 * Real-time Nebula Shader backdrop (inspired by MIT GLSL shader-wallpapers / OpenDiffuse).
 * Uses Android 13+ native AGSL RuntimeShader for GPU fluid domain warping, and falls back
 * seamlessly to a matching multi-orb fluid glow Canvas on Android 8-12 (API 26-32).
 */
@Composable
internal fun NebulaShaderBackdrop(animate: Boolean) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        AgslNebulaBackdrop(animate = animate)
    } else {
        FallbackNebulaBackdrop(animate = animate)
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun AgslNebulaBackdrop(animate: Boolean) {
    val shader = remember { runCatching { RuntimeShader(NEBULA_AGSL_SOURCE) }.getOrNull() }
    if (shader == null) {
        FallbackNebulaBackdrop(animate = animate)
        return
    }
    val phase = rememberLoopPhase(animate = animate, durationMillis = 24_000, label = "agslNebula")
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        shader.setFloatUniform("uResolution", w, h)
        shader.setFloatUniform("uTime", phase * 6.2831855f)
        drawRect(brush = ShaderBrush(shader))
    }
}

@Composable
private fun FallbackNebulaBackdrop(animate: Boolean) {
    val phase = rememberLoopPhase(animate = animate, durationMillis = 22_000, label = "fallbackNebula")
    Canvas(Modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.verticalGradient(
                listOf(Color(0xFF070A16), Color(0xFF13132B), Color(0xFF070B17)),
            ),
        )
        val a = phase * 2.0 * PI
        val r = maxOf(size.width, size.height) * 0.65f
        val orbs = listOf(
            Triple(Offset(size.width * (0.3f + 0.15f * cos(a).toFloat()), size.height * (0.35f + 0.12f * sin(a).toFloat())), Color(0x4A7C4DFF), r),
            Triple(Offset(size.width * (0.7f - 0.14f * sin(a).toFloat()), size.height * (0.55f + 0.10f * cos(a).toFloat())), Color(0x3D26C6DA), r * 0.9f),
            Triple(Offset(size.width * (0.5f + 0.10f * cos(a * 2).toFloat()), size.height * (0.72f - 0.08f * sin(a).toFloat())), Color(0x36F4B860), r * 0.8f),
        )
        for ((center, color, radius) in orbs) {
            drawCircle(
                brush = Brush.radialGradient(listOf(color, Color.Transparent), center = center, radius = radius),
                center = center,
                radius = radius,
            )
        }
    }
}

@Composable
private fun rememberLoopPhase(animate: Boolean, durationMillis: Int, label: String): Float {
    if (!animate) return 0.18f
    val transition = rememberInfiniteTransition(label = label)
    val value by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "${label}Phase",
    )
    return value
}

/**
 * Clean-room AGSL domain-warped cosmic nebula shader (MIT / GlimmerDesk original).
 * Designed for low fragment cost and subtle contrast behind clock typography.
 */
private const val NEBULA_AGSL_SOURCE = """
uniform float2 uResolution;
uniform float uTime;

float wave(float2 p, float t) {
    float v = 0.0;
    v += sin(p.x * 2.4 + t + sin(p.y * 1.9 - t * 0.6));
    v += 0.55 * cos(p.y * 2.8 - t * 0.8 + cos(p.x * 2.1 + t * 0.5));
    v += 0.35 * sin((p.x + p.y) * 3.1 + t * 0.7);
    return v * 0.33 + 0.5;
}

half4 main(float2 fragCoord) {
    float2 uv = (fragCoord - 0.5 * uResolution) / min(uResolution.x, uResolution.y);
    float2 q = float2(
        wave(uv + float2(0.2, 0.7), uTime),
        wave(uv + float2(1.4, -0.5), uTime * 0.8)
    );
    float f = wave(uv + 0.85 * q, uTime * 0.6);

    float3 deep = float3(0.03, 0.05, 0.11);
    float3 violet = float3(0.18, 0.13, 0.36);
    float3 cyan = float3(0.09, 0.34, 0.48);
    float3 gold = float3(0.54, 0.39, 0.18);

    float3 col = mix(deep, violet, smoothstep(0.18, 0.78, f));
    col = mix(col, cyan, smoothstep(0.32, 0.88, q.x) * 0.65);
    col = mix(col, gold, smoothstep(0.55, 0.96, q.y * f) * 0.55);

    float vignette = 1.0 - smoothstep(0.45, 1.35, length(uv));
    col *= (0.58 + 0.42 * vignette);
    return half4(half3(col), 1.0h);
}
"""
