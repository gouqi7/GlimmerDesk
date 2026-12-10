package app.screenclock.ui.desk

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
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
import app.screenclock.domain.desk.DeskPosition
import app.screenclock.domain.desk.DeskWidgetId
import app.screenclock.domain.desk.DeskWidgetLayout
import app.screenclock.domain.desk.WeatherWidgetStyle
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
    val cityLabel: String?,
    val widgetOrder: List<DeskWidgetId>,
    val layouts: Map<DeskWidgetId, DeskWidgetLayout>,
    val landscape: Boolean,
    val editing: Boolean,
    val onMove: ((DeskWidgetId, DeskPosition) -> Unit)?,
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
 * One widget is a movable frame positioned by the centre fraction of the free area.
 * [onMove] is null outside edit mode, which also removes drag and move actions.
 */
@Composable
internal fun DeskWidget(
    id: DeskWidgetId,
    layout: DeskWidgetLayout,
    editing: Boolean,
    landscape: Boolean,
    onMove: ((DeskPosition) -> Unit)?,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        val density = LocalDensity.current
        val inset = 12.dp
        val freeWidth = (maxWidth - inset * 2).coerceAtLeast(0.dp)
        val freeHeight = (maxHeight - inset * 2).coerceAtLeast(0.dp)
        val width = when (id) {
            DeskWidgetId.Clock -> minOf(freeWidth * if (landscape) 0.60f else 0.86f, 640.dp)
            DeskWidgetId.Weather -> minOf(freeWidth * if (landscape) 0.56f else 0.84f, 360.dp)
            DeskWidgetId.Pet -> minOf(freeWidth * if (landscape) 0.28f else 0.44f, 190.dp)
            DeskWidgetId.Music -> minOf(freeWidth * if (landscape) 0.44f else 0.78f, 320.dp)
            DeskWidgetId.AiBalance -> minOf(freeWidth * if (landscape) 0.30f else 0.46f, 220.dp)
            DeskWidgetId.Voice -> minOf(freeWidth * if (landscape) 0.30f else 0.46f, 220.dp)
        }
        val height = when (id) {
            DeskWidgetId.Clock -> minOf(freeHeight * if (landscape) 0.60f else 0.46f, width * 0.52f)
            DeskWidgetId.Weather -> 64.dp
            DeskWidgetId.Pet -> 104.dp
            DeskWidgetId.Music -> 72.dp
            DeskWidgetId.AiBalance -> 76.dp
            DeskWidgetId.Voice -> 72.dp
        }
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
        val lastMove by rememberUpdatedState(onMove)
        val drag = if (onMove == null) {
            Modifier
        } else {
            Modifier.pointerInput(travelX, travelY) {
                var dragged = lastPosition
                detectDragGestures(
                    onDragStart = { dragged = lastPosition },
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
                .then(drag)
                .then(
                    if (editing) {
                        Modifier.border(
                            width = 1.dp,
                            color = if (id.isReserved) Color(0x99F4C874) else GlassDarkBorder,
                            shape = RoundedCornerShape(18.dp),
                        )
                    } else {
                        Modifier
                    },
                )
                .padding(if (editing) 2.dp else 0.dp),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

/** The clock keeps its selected face style inside a clean rounded desk card. */
@Composable
private fun DeskClockCard(model: DeskWidgetModel) {
    Box(
        Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(20.dp)),
    ) {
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
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun DeskWeatherCard(model: DeskWidgetModel) {
    val hasData = !model.weatherLine.isNullOrBlank() || !model.cityLabel.isNullOrBlank()
    if (!hasData && !model.editing) return
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier
            .widthIn(max = 360.dp)
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.54f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        val line = model.weatherLine ?: stringResource(R.string.desk_widget_weather)
        when (model.weatherStyle) {
            WeatherWidgetStyle.Line -> WeatherLine(
                text = line,
                color = FaceBright,
                maxWidth = 320.dp,
            )
            WeatherWidgetStyle.Card -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                WeatherLine(text = line, color = FaceBright, maxWidth = 320.dp)
                if (!model.cityLabel.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = model.cityLabel,
                        color = FaceBright.copy(alpha = 0.78f),
                        fontSize = 12.sp,
                        maxLines = 1,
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
private fun DeskReservedSlotCard(id: DeskWidgetId) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(shape)
            .background(Color(0xB811192A))
            .padding(horizontal = 12.dp, vertical = 8.dp),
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
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.desk_reserved_badge),
                color = Color(0xFFF6D28B),
                fontSize = 10.sp,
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
            fontSize = 11.sp,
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
            // Reserved slots only render in edit mode so the live ambient desk stays uncluttered.
            if (id.isReserved && !model.editing) continue
            DeskWidget(
                id = id,
                layout = layout,
                editing = model.editing,
                landscape = model.landscape,
                onMove = model.onMove?.let { move -> { position -> move(id, position) } },
            ) {
                when (id) {
                    DeskWidgetId.Clock -> DeskClockCard(model)
                    DeskWidgetId.Weather -> DeskWeatherCard(model)
                    DeskWidgetId.Pet,
                    DeskWidgetId.Music,
                    DeskWidgetId.AiBalance,
                    DeskWidgetId.Voice,
                    -> DeskReservedSlotCard(id)
                }
            }
        }
    }
}
