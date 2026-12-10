package app.screenclock.ui.desk

import androidx.annotation.RawRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Constraints
import app.screenclock.R
import app.screenclock.data.desk.decodeSampledWallpaper
import app.screenclock.domain.desk.DeskBackgroundId
import app.screenclock.domain.desk.DeskConfig
import app.screenclock.ui.Ink
import app.screenclock.ui.theme.portrait.LoopingBackdropVideo
import app.screenclock.ui.theme.portrait.LoopingFileBackdropVideo
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val VIDEO_ASPECT = 16f / 9f

/** Full-window ambient background beneath every desk widget. */
@Composable
internal fun DeskBackground(
    desk: DeskConfig,
    animate: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(modifier.background(Ink)) {
        when (desk.background) {
            DeskBackgroundId.Ink -> Unit
            DeskBackgroundId.Portrait -> VideoBackdrop(
                rawResId = R.raw.screensaver_portrait,
                animate = animate,
                focusXFraction = 0.30f,
                poster = {
                    Image(
                        painter = painterResource(R.drawable.portrait_poster),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                    )
                },
            )
            DeskBackgroundId.Tunnel -> VideoBackdrop(
                rawResId = R.raw.screensaver_tunnel,
                animate = animate,
                focusXFraction = 0.50f,
                poster = {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    listOf(Color(0xFF1D2D56), Color(0xFF0C1222), Color(0xFF05070D)),
                                ),
                            ),
                    )
                },
            )
            DeskBackgroundId.Glitch -> VideoBackdrop(
                rawResId = R.raw.screensaver_glitch,
                animate = animate,
                focusXFraction = 0.50f,
                poster = {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF0B1424), Color(0xFF152538), Color(0xFF0A0F1A)),
                                ),
                            ),
                    )
                },
            )
            DeskBackgroundId.Aurora -> AuroraBackdrop(animate = animate)
            DeskBackgroundId.Starfield -> StarfieldBackdrop(animate = animate)
            DeskBackgroundId.Waves -> WavesBackdrop(animate = animate)
            DeskBackgroundId.PixelRain -> PixelRainBackdrop(animate = animate)
            DeskBackgroundId.NebulaShader -> NebulaShaderBackdrop(animate = animate)
            DeskBackgroundId.OnlineWallpaper,
            DeskBackgroundId.CustomMedia,
            -> CachedMediaBackdrop(
                filePath = desk.wallpaperFilePath,
                isVideo = desk.wallpaperIsVideo,
                animate = animate && desk.wallpaperMotion,
            )
        }
    }
}

@Composable
private fun CachedMediaBackdrop(
    filePath: String?,
    isVideo: Boolean,
    animate: Boolean,
) {
    if (filePath.isNullOrBlank()) {
        AuroraBackdrop(animate = animate)
        return
    }
    if (isVideo) {
        Box(Modifier.fillMaxSize()) {
            AuroraBackdrop(animate = false)
            if (animate) {
                LoopingFileBackdropVideo(filePath = filePath, modifier = Modifier.fillMaxSize())
            }
            ReadabilityScrim()
        }
        return
    }
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = filePath) {
        value = withContext(Dispatchers.IO) {
            decodeSampledWallpaper(filePath)?.asImageBitmap()
        }
    }
    val drift = if (animate) {
        val transition = rememberInfiniteTransition(label = "kenBurns")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 26_000, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "drift",
        )
        value
    } else {
        0f
    }
    Box(Modifier.fillMaxSize()) {
        val ready = bitmap
        if (ready != null) {
            val scale = 1.0f + drift * 0.08f
            val shiftFraction = (drift - 0.5f) * 0.03f
            Image(
                bitmap = ready,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = size.width * shiftFraction
                        translationY = size.height * (-shiftFraction * 0.6f)
                    },
            )
            ReadabilityScrim()
        } else {
            AuroraBackdrop(animate = animate)
        }
    }
}

@Composable
private fun ReadabilityScrim() {
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.42f),
                    0.45f to Color.Black.copy(alpha = 0.14f),
                    1f to Color.Black.copy(alpha = 0.34f),
                ),
            ),
    )
}

@Composable
private fun VideoBackdrop(
    @RawRes rawResId: Int,
    animate: Boolean,
    focusXFraction: Float,
    poster: @Composable () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.layout { measurable, constraints ->
                val w = constraints.maxWidth
                val h = constraints.maxHeight
                val videoWidth = maxOf(w, (h * VIDEO_ASPECT).roundToInt())
                val videoHeight = maxOf(h, (w / VIDEO_ASPECT).roundToInt())
                val media = measurable.measure(Constraints.fixed(videoWidth, videoHeight))
                val x = (w / 2f - videoWidth * focusXFraction).roundToInt().coerceIn(w - videoWidth, 0)
                layout(w, h) { media.place(x, (h - videoHeight) / 2) }
            },
        ) {
            poster()
            if (animate) LoopingBackdropVideo(rawResId = rawResId, modifier = Modifier.fillMaxSize())
        }
        ReadabilityScrim()
    }
}

/**
 * GlimmerDesk signature dynamic backdrop: deep midnight sky with gently breathing
 * warm-starlight and pale-cyan aurora orbs. Pure Compose canvas, minimal GPU/battery cost.
 */
@Composable
private fun AuroraBackdrop(animate: Boolean) {
    val phase = if (animate) {
        val transition = rememberInfiniteTransition(label = "glimmerAurora")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 16_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "phase",
        )
        value
    } else {
        0.15f
    }
    Canvas(Modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.verticalGradient(
                listOf(Color(0xFF0A0F1D), Color(0xFF0F172B), Color(0xFF070A12)),
            ),
        )
        val angle = phase * 2.0 * PI
        val radius = maxOf(size.width, size.height) * 0.62f
        val warmCenter = Offset(
            x = size.width * (0.28f + 0.12f * cos(angle).toFloat()),
            y = size.height * (0.28f + 0.08f * sin(angle).toFloat()),
        )
        val cyanCenter = Offset(
            x = size.width * (0.74f + 0.12f * sin(angle).toFloat()),
            y = size.height * (0.68f + 0.09f * cos(angle).toFloat()),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x42F4C874), Color(0x14D89D4A), Color.Transparent),
                center = warmCenter,
                radius = radius,
            ),
            center = warmCenter,
            radius = radius,
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x3686DCFF), Color(0x123C7AB8), Color.Transparent),
                center = cyanCenter,
                radius = radius * 1.05f,
            ),
            center = cyanCenter,
            radius = radius * 1.05f,
        )
    }
}
