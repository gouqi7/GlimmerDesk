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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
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
            DeskWidgetId.Pet -> minOf(freeWidth * if (landscape) 0.26f else 0.42f, 184.dp)
            DeskWidgetId.Music -> minOf(freeWidth * if (landscape) 0.42f else 0.74f, 300.dp)
            DeskWidgetId.AiBalance -> minOf(freeWidth * if (landscape) 0.28f else 0.44f, 210.dp)
            DeskWidgetId.Voice -> minOf(freeWidth * if (landscape) 0.28f else 0.44f, 210.dp)
        }
        val baseHeight = when (id) {
            DeskWidgetId.Clock -> minOf(freeHeight * if (landscape) 0.54f else 0.40f, baseWidth * 0.50f)
            DeskWidgetId.Weather -> 66.dp
            DeskWidgetId.Pet -> 104.dp
            DeskWidgetId.Music -> 74.dp
            DeskWidgetId.AiBalance -> 78.dp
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
            listOf(
                CustomAccessibilityAction(leftLabel) {
                    onMove(DeskPosition.of(position.x - 0.05f, position.y)); true
                },
                CustomAccessibilityAction(rightLabel) {
                    onMove(DeskPosition.of(position.x + 0.05f, position.y)); true
                },
                CustomAccessibilityAction(upLabel) {
                    onMove(DeskPosition.of(position.x, position.y - 0.05f)); true
                },
                CustomAccessibilityAction(downLabel) {
                    onMove(DeskPosition.of(position.x, position.y + 0.05f)); true
                },
            )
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

            // Active selection badge (top-start) and drag-to-resize handle (bottom-end).
            if (editing && selected) {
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
                if (onResize != null) {
                    ResizeCornerHandle(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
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

@Composable
private fun ResizeCornerHandle(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(GlimmerGold)
            .border(1.5.dp, Color(0xFF0E1424), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(12.dp)) {
            val ink = Color(0xFF0E1424)
            drawLine(
                color = ink,
                start = Offset(2f, 2f),
                end = Offset(size.width - 2f, size.height - 2f),
                strokeWidth = 2.4f,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = ink,
                start = Offset(size.width - 2f, size.height - 2f),
                end = Offset(size.width - 7f, size.height - 2f),
                strokeWidth = 2.4f,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = ink,
                start = Offset(size.width - 2f, size.height - 2f),
                end = Offset(size.width - 2f, size.height - 7f),
                strokeWidth = 2.4f,
                cap = StrokeCap.Round,
            )
        }
    }
}

/** The clock floats transparently over dynamic backgrounds by default, or sits inside a sleek glass card. */
@Composable
private fun DeskClockCard(model: DeskWidgetModel) {
    val floatTransparent = model.clockTransparentBackdrop && model.dynamicBackground
    val shape = RoundedCornerShape(20.dp)
    val glassBackdrop = if (floatTransparent && (model.theme == ClockThemeId.Flip || model.theme == ClockThemeId.Minimal || model.theme == ClockThemeId.Tube)) {
        Modifier
            .fillMaxSize()
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.22f))
    } else {
        Modifier
            .fillMaxSize()
            .clip(shape)
    }
    Box(modifier = glassBackdrop) {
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
            transparentBackdrop = floatTransparent,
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
 * Reserved extension slot placeholder shown during desk layout editing so users can
 * pre-plan where Pet / Music / AI Balance / Xiaozhi Voice will live once activated.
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
                    DeskWidgetId.Pet,
                    DeskWidgetId.Music,
                    DeskWidgetId.AiBalance,
                    DeskWidgetId.Voice,
                    -> DeskReservedSlotCard(id, scale)
                }
            }
        }
    }
}
