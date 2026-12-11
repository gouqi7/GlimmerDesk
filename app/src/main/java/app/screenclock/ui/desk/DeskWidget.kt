package app.screenclock.ui.desk

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.screenclock.R
import app.screenclock.domain.ai.AiBalancePreferences
import app.screenclock.domain.ai.formatTokenCount
import app.screenclock.domain.desk.DESK_SCALE_MAX
import app.screenclock.domain.desk.DESK_SCALE_MIN
import app.screenclock.domain.desk.DeskPosition
import app.screenclock.domain.desk.DeskWidgetId
import app.screenclock.domain.desk.DeskWidgetLayout
import app.screenclock.domain.desk.WeatherWidgetStyle
import app.screenclock.domain.desk.normalizeDeskScale
import app.screenclock.domain.time.ClockThemeId
import app.screenclock.domain.time.ColorwayId
import app.screenclock.domain.time.DatePosition
import app.screenclock.domain.time.DigitSize
import app.screenclock.domain.time.FaceTime
import app.screenclock.ui.FaceBright
import app.screenclock.ui.GlassDarkBorder
import app.screenclock.ui.theme.ThemedClock
import app.screenclock.ui.theme.weather.WeatherLine
import kotlin.math.roundToInt

private val GlimmerGold = Color(0xFFF6D28B)
private val GlimmerCyan = Color(0xFF7DD3FC)

/** Everything one frame needs; the shell assembles it, the widget only draws. */
internal data class DeskWidgetModel(
    val face: FaceTime,
    val dateLine: String?,
    val weatherLine: String?,
    val occasionLine: String?,
    val colorway: ColorwayId,
    val theme: ClockThemeId,
    val datePosition: DatePosition,
    val digitSize: DigitSize,
    val expanded: Boolean,
    val animate: Boolean,
    val weatherStyle: WeatherWidgetStyle,
    val weatherEnabled: Boolean,
    val cityLabel: String?,
    val aiBalance: AiBalancePreferences,
    val clockTransparentBackdrop: Boolean,
    val dynamicBackground: Boolean,
    val widgetOrder: List<DeskWidgetId>,
    val layouts: Map<DeskWidgetId, DeskWidgetLayout>,
    val landscape: Boolean,
    val editing: Boolean,
    val selectedWidget: DeskWidgetId?,
    val onSelect: ((DeskWidgetId) -> Unit)?,
    val onMove: ((DeskWidgetId, DeskPosition) -> Unit)?,
    val onResize: ((DeskWidgetId, Float) -> Unit)?,
    val onOccasionClick: (() -> Unit)?,
)

internal fun deskWidgetTitleRes(id: DeskWidgetId): Int = when (id) {
    DeskWidgetId.Clock -> R.string.desk_widget_clock
    DeskWidgetId.Weather -> R.string.desk_widget_weather
    DeskWidgetId.Pet -> R.string.desk_widget_pet
    DeskWidgetId.Music -> R.string.desk_widget_music
    DeskWidgetId.AiBalance -> R.string.desk_widget_ai_balance
    DeskWidgetId.Voice -> R.string.desk_widget_voice
}

internal fun deskWidgetReservedHintRes(id: DeskWidgetId): Int = when (id) {
    DeskWidgetId.Pet -> R.string.desk_widget_pet_hint
    DeskWidgetId.Music -> R.string.desk_widget_music_hint
    DeskWidgetId.AiBalance -> R.string.desk_widget_ai_balance_hint
    DeskWidgetId.Voice -> R.string.desk_widget_voice_hint
    else -> R.string.desk_reserved_badge
}

/**
 * One widget is a movable and resizable frame positioned by the centre fraction of the free area.
 * Outside edit mode all drag/resize handles are removed so normal interaction stays crisp.
 */
@Composable
internal fun DeskWidget(
    id: DeskWidgetId,
    layout: DeskWidgetLayout,
    editing: Boolean,
    selected: Boolean,
    landscape: Boolean,
    onSelect: (() -> Unit)?,
    onMove: ((DeskPosition) -> Unit)?,
    onResize: ((Float) -> Unit)?,
    modifier: Modifier = Modifier,
    content: @Composable (scale: Float) -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        val density = LocalDensity.current
        val inset = 12.dp
        val freeWidth = (maxWidth - inset * 2).coerceAtLeast(48.dp)
        val freeHeight = (maxHeight - inset * 2).coerceAtLeast(48.dp)
        val scale = layout.normalizedScale

        val baseWidth = when (id) {
            DeskWidgetId.Clock -> minOf(freeWidth * if (landscape) 0.58f else 0.84f, 580.dp)
            DeskWidgetId.Weather -> minOf(freeWidth * if (landscape) 0.46f else 0.78f, 320.dp)
            DeskWidgetId.AiBalance -> minOf(freeWidth * if (landscape) 0.36f else 0.76f, 290.dp)
            DeskWidgetId.Pet -> minOf(freeWidth * if (landscape) 0.26f else 0.42f, 184.dp)
            DeskWidgetId.Music -> minOf(freeWidth * if (landscape) 0.42f else 0.74f, 300.dp)
            DeskWidgetId.Voice -> minOf(freeWidth * if (landscape) 0.28f else 0.44f, 210.dp)
        }
        val baseHeight = when (id) {
            DeskWidgetId.Clock -> minOf(freeHeight * if (landscape) 0.54f else 0.40f, baseWidth * 0.50f)
            DeskWidgetId.Weather -> 66.dp
            DeskWidgetId.AiBalance -> 124.dp
            DeskWidgetId.Pet -> 104.dp
            DeskWidgetId.Music -> 74.dp
            DeskWidgetId.Voice -> 74.dp
        }
        val width = (baseWidth * scale).coerceIn(minOf(110.dp, freeWidth), freeWidth)
        val height = (baseHeight * scale).coerceIn(minOf(48.dp, freeHeight), freeHeight)
        val baseWidthPx = with(density) { baseWidth.toPx() }.coerceAtLeast(1f)
        val baseHeightPx = with(density) { baseHeight.toPx() }.coerceAtLeast(1f)

        val travelX = with(density) { (freeWidth - width).toPx() }.coerceAtLeast(1f)
        val travelY = with(density) { (freeHeight - height).toPx() }.coerceAtLeast(1f)
        val insetPx = with(density) { inset.roundToPx() }
        val position = layout.position
        val label = stringResource(deskWidgetTitleRes(id))
        val leftLabel = stringResource(R.string.desk_move_left)
        val rightLabel = stringResource(R.string.desk_move_right)
        val upLabel = stringResource(R.string.desk_move_up)
        val downLabel = stringResource(R.string.desk_move_down)
        val growLabel = stringResource(R.string.desk_resize_larger)
        val shrinkLabel = stringResource(R.string.desk_resize_smaller)

        val lastPosition by rememberUpdatedState(position)
        val lastScale by rememberUpdatedState(scale)
        val lastSelect by rememberUpdatedState(onSelect)
        val lastMove by rememberUpdatedState(onMove)
        val lastResize by rememberUpdatedState(onResize)

        val tapToSelect = if (!editing || onSelect == null) {
            Modifier
        } else {
            Modifier.pointerInput(id) {
                detectTapGestures(onTap = { lastSelect?.invoke() })
            }
        }
        val drag = if (onMove == null) {
            Modifier
        } else {
            Modifier.pointerInput(id, travelX, travelY) {
                var dragged = lastPosition
                detectDragGestures(
                    onDragStart = {
                        lastSelect?.invoke()
                        dragged = lastPosition
                    },
                    onDrag = { change, delta ->
                        change.consume()
                        dragged = dragged.movedBy(delta.x, delta.y, travelX, travelY)
                        lastMove?.invoke(dragged)
                    },
                )
            }
        }
        val actions = if (onMove == null) {
            emptyList()
        } else {
            buildList {
                add(CustomAccessibilityAction(leftLabel) { onMove(DeskPosition.of(position.x - 0.05f, position.y)); true })
                add(CustomAccessibilityAction(rightLabel) { onMove(DeskPosition.of(position.x + 0.05f, position.y)); true })
                add(CustomAccessibilityAction(upLabel) { onMove(DeskPosition.of(position.x, position.y - 0.05f)); true })
                add(CustomAccessibilityAction(downLabel) { onMove(DeskPosition.of(position.x, position.y + 0.05f)); true })
                if (onResize != null) {
                    add(CustomAccessibilityAction(growLabel) { onResize(normalizeDeskScale(scale + 0.1f)); true })
                    add(CustomAccessibilityAction(shrinkLabel) { onResize(normalizeDeskScale(scale - 0.1f)); true })
                }
            }
        }
        val borderColor = when {
            !editing -> Color.Transparent
            selected -> GlimmerGold
            id.isReserved -> GlimmerGold.copy(alpha = 0.45f)
            else -> GlassDarkBorder.copy(alpha = 0.72f)
        }
        Box(
            Modifier
                .absoluteOffset {
                    IntOffset(
                        insetPx + (travelX * position.x).roundToInt(),
                        insetPx + (travelY * position.y).roundToInt(),
                    )
                }
                .size(width, height)
                .testTag("desk-${id.key}")
                .semantics {
                    contentDescription = label
                    if (actions.isNotEmpty()) customActions = actions
                }
                .then(tapToSelect)
                .then(drag)
                .then(
                    if (editing) {
                        Modifier.border(
                            width = if (selected) 1.8.dp else 1.dp,
                            color = borderColor,
                            shape = RoundedCornerShape(20.dp),
                        )
                    } else {
                        Modifier
                    },
                )
                .padding(if (editing) 2.dp else 0.dp),
            contentAlignment = Alignment.Center,
        ) {
            content(scale)

            // Active selection badge (only on tall enough widgets to avoid overlapping compact weather text)
            // and generous 44dp touch-target resize handle at bottom-end.
            if (editing && selected) {
                if (height >= 72.dp) {
                    Text(
                        text = "$label · ${(scale * 100).roundToInt()}%",
                        color = Color(0xFF0E1424),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(GlimmerGold)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                if (onResize != null) {
                    ResizeCornerHandle(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .testTag("desk-resize-${id.key}")
                            .pointerInput(id, baseWidthPx, baseHeightPx) {
                                var runningScale = lastScale
                                detectDragGestures(
                                    onDragStart = {
                                        lastSelect?.invoke()
                                        runningScale = lastScale
                                    },
                                    onDrag = { change, delta ->
                                        change.consume()
                                        val ds = ((delta.x / baseWidthPx) + (delta.y / baseHeightPx)) * 0.65f
                                        runningScale = normalizeDeskScale(
                                            (runningScale + ds).coerceIn(DESK_SCALE_MIN, DESK_SCALE_MAX),
                                        )
                                        lastResize?.invoke(runningScale)
                                    },
                                )
                            },
                    )
                }
            }
        }
    }
}

/** 44dp invisible touch area with a crisp 24dp gold corner handle inside so resizing never triggers drag. */
@Composable
private fun ResizeCornerHandle(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(44.dp),
        contentAlignment = Alignment.BottomEnd,
    ) {
        Box(
            modifier = Modifier
                .padding(4.dp)
                .size(24.dp)
                .clip(CircleShape)
                .background(GlimmerGold)
                .border(1.5.dp, Color(0xFF0E1424), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(11.dp)) {
                val ink = Color(0xFF0E1424)
                drawLine(
                    color = ink,
                    start = Offset(2f, 2f),
                    end = Offset(size.width - 2f, size.height - 2f),
                    strokeWidth = 2.3f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = ink,
                    start = Offset(size.width - 2f, size.height - 2f),
                    end = Offset(size.width - 6.5f, size.height - 2f),
                    strokeWidth = 2.3f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = ink,
                    start = Offset(size.width - 2f, size.height - 2f),
                    end = Offset(size.width - 2f, size.height - 6.5f),
                    strokeWidth = 2.3f,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

/**
 * Pure clock widget card: every clock face floats cleanly over the desk background without
 * drawing a duplicate scene behind it, with an optional subtle translucent glass backing.
 */
@Composable
private fun DeskClockCard(model: DeskWidgetModel) {
    val shape = RoundedCornerShape(20.dp)
    val surfaceModifier = if (model.clockTransparentBackdrop) {
        Modifier
            .fillMaxSize()
            .clip(shape)
    } else {
        Modifier
            .fillMaxSize()
            .clip(shape)
            .background(Color(0x8A0B1120))
            .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
    }
    Box(modifier = surfaceModifier) {
        ThemedClock(
            theme = model.theme,
            colorway = model.colorway,
            face = model.face,
            dateLine = model.dateLine,
            weatherLine = null,
            occasionLine = model.occasionLine,
            expanded = model.expanded,
            animate = model.animate,
            datePosition = model.datePosition,
            digitSize = model.digitSize,
            onOccasionClick = model.onOccasionClick,
            transparentBackdrop = true,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun DeskWeatherCard(model: DeskWidgetModel, scale: Float) {
    val hasData = !model.weatherLine.isNullOrBlank() || !model.cityLabel.isNullOrBlank()
    if (!hasData && !model.editing) return
    val shape = RoundedCornerShape(18.dp)
    Box(
        Modifier
            .fillMaxSize()
            .clip(shape)
            .background(Color(0x960E1526))
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
            .padding(horizontal = (12f * scale).dp.coerceIn(8.dp, 22.dp), vertical = (7f * scale).dp.coerceIn(5.dp, 14.dp)),
        contentAlignment = Alignment.Center,
    ) {
        val line = model.weatherLine ?: if (!model.weatherEnabled) {
            stringResource(R.string.desk_weather_placeholder_off)
        } else {
            stringResource(R.string.desk_widget_weather)
        }
        val mainSize = (15f * scale).coerceIn(11f, 24f).sp
        val subSize = (11.5f * scale).coerceIn(9.5f, 17f).sp
        when (model.weatherStyle) {
            WeatherWidgetStyle.Line -> WeatherLine(
                text = line,
                color = FaceBright,
                maxWidth = 360.dp,
                size = mainSize,
            )
            WeatherWidgetStyle.Card -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                WeatherLine(text = line, color = FaceBright, maxWidth = 360.dp, size = mainSize)
                if (!model.cityLabel.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = model.cityLabel,
                        color = FaceBright.copy(alpha = 0.78f),
                        fontSize = subSize,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Live AI Balance desk widget: displays remaining / consumed tokens from CLI Proxy API Management Center
 * plus a glowing area sparkline of hourly token consumption.
 */
@Composable
private fun DeskAiBalanceCard(model: DeskWidgetModel, scale: Float) {
    val prefs = model.aiBalance
    val cache = prefs.cache
    if (!prefs.enabled && !model.editing) return
    val shape = RoundedCornerShape(18.dp)
    val padH = (12f * scale).dp.coerceIn(8.dp, 20.dp)
    val padV = (9f * scale).dp.coerceIn(6.dp, 16.dp)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(Color(0xA60C1324))
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
            .padding(horizontal = padH, vertical = padV),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.desk_widget_ai_balance),
                color = FaceBright.copy(alpha = 0.76f),
                fontSize = (11f * scale).coerceIn(9.5f, 15f).sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
            val badgeText = when {
                cache != null -> stringResource(R.string.ai_balance_requests_short, cache.totalRequests)
                !prefs.isConfigured -> stringResource(R.string.ai_balance_not_configured)
                else -> stringResource(R.string.ai_balance_waiting)
            }
            Text(
                text = badgeText,
                color = GlimmerCyan.copy(alpha = 0.86f),
                fontSize = (10f * scale).coerceIn(8.5f, 13.5f).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        val headline = when {
            cache == null -> stringResource(R.string.ai_balance_placeholder)
            cache.remainingTokens != null -> stringResource(
                R.string.ai_balance_remaining_value,
                formatTokenCount(cache.remainingTokens),
            )
            else -> stringResource(
                R.string.ai_balance_used_value,
                formatTokenCount(cache.totalTokens),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = headline,
                color = if (cache != null) GlimmerGold else FaceBright.copy(alpha = 0.65f),
                fontSize = (17.5f * scale).coerceIn(13f, 28f).sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (cache != null && cache.remainingTokens != null) {
                Text(
                    text = stringResource(R.string.ai_balance_used_compact, formatTokenCount(cache.totalTokens)),
                    color = FaceBright.copy(alpha = 0.62f),
                    fontSize = (10f * scale).coerceIn(8.5f, 13.5f).sp,
                    maxLines = 1,
                )
            }
        }

        val series = cache?.hourlyTokens?.takeIf { it.size >= 2 }
            ?: if (model.editing) listOf(12L, 28L, 19L, 42L, 35L, 58L, 47L, 64L) else emptyList()
        if (series.size >= 2) {
            AiTokenSparkline(
                points = series,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(top = 4.dp),
            )
        } else {
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
internal fun AiTokenSparkline(
    points: List<Long>,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        if (points.size < 2 || size.width <= 4f || size.height <= 4f) return@Canvas
        val maxVal = points.maxOrNull()?.coerceAtLeast(1L) ?: 1L
        val stepX = size.width / (points.size - 1).coerceAtLeast(1)
        val topPad = 4f
        val bottomPad = 2f
        val usableH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        val coords = points.mapIndexed { idx, value ->
            val ratio = (value.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
            Offset(
                x = idx * stepX,
                y = topPad + (1f - ratio) * usableH,
            )
        }
        val linePath = Path().apply {
            moveTo(coords.first().x, coords.first().y)
            for (i in 1 until coords.size) {
                val prev = coords[i - 1]
                val curr = coords[i]
                val midX = (prev.x + curr.x) / 2f
                cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
            }
        }
        val fillPath = Path().apply {
            addPath(linePath)
            lineTo(coords.last().x, size.height)
            lineTo(coords.first().x, size.height)
            close()
        }
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(GlimmerGold.copy(alpha = 0.34f), Color.Transparent),
                startY = topPad,
                endY = size.height,
            ),
        )
        drawPath(
            path = linePath,
            brush = Brush.horizontalGradient(listOf(GlimmerCyan, GlimmerGold)),
            style = Stroke(width = 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        val last = coords.last()
        drawCircle(color = GlimmerGold, radius = 3.5f, center = last)
    }
}

/**
 * Reserved extension slot placeholder shown during desk layout editing so users can
 * pre-plan where Pet / Music / Xiaozhi Voice will live once activated.
 */
@Composable
private fun DeskReservedSlotCard(id: DeskWidgetId, scale: Float) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(Color(0xBD101829))
            .padding(horizontal = (10f * scale).dp.coerceIn(8.dp, 20.dp), vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(deskWidgetTitleRes(id)),
                color = FaceBright,
                fontSize = (13f * scale).coerceIn(11f, 19f).sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.desk_reserved_badge),
                color = GlimmerGold,
                fontSize = (10f * scale).coerceIn(9f, 13f).sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0x33F6D28B))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = stringResource(deskWidgetReservedHintRes(id)),
            color = FaceBright.copy(alpha = 0.68f),
            fontSize = (11f * scale).coerceIn(9.5f, 15f).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Places every visible widget in z order inside one clipping layer. */
@Composable
internal fun DeskWidgets(
    model: DeskWidgetModel,
    modifier: Modifier = Modifier,
) {
    Box(modifier.clipToBounds()) {
        val ordered = model.widgetOrder
            .mapNotNull { id -> model.layouts[id]?.let { id to it } }
            .sortedBy { it.second.zIndex }
        for ((id, layout) in ordered) {
            if (id.isReserved && !model.editing) continue
            DeskWidget(
                id = id,
                layout = layout,
                editing = model.editing,
                selected = model.selectedWidget == id,
                landscape = model.landscape,
                onSelect = model.onSelect?.let { select -> { select(id) } },
                onMove = model.onMove?.let { move -> { position -> move(id, position) } },
                onResize = model.onResize?.let { resize -> { scale -> resize(id, scale) } },
            ) { scale ->
                when (id) {
                    DeskWidgetId.Clock -> DeskClockCard(model)
                    DeskWidgetId.Weather -> DeskWeatherCard(model, scale)
                    DeskWidgetId.AiBalance -> DeskAiBalanceCard(model, scale)
                    DeskWidgetId.Pet,
                    DeskWidgetId.Music,
                    DeskWidgetId.Voice,
                    -> DeskReservedSlotCard(id, scale)
                }
            }
        }
    }
}
