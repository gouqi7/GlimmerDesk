package app.screenclock.ui.theme.fluid

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import app.screenclock.domain.time.FaceTime
import app.screenclock.ui.FluidInk
import app.screenclock.ui.theme.ClockScaffold
import app.screenclock.ui.theme.SplitDigits
import app.screenclock.ui.theme.ThemeFont
import app.screenclock.ui.theme.digital.digitalStyle
import app.screenclock.ui.theme.rememberThemeFamily
import app.screenclock.ui.theme.scene.FluidScene
import app.screenclock.ui.theme.scene.sceneDigitSize

/**
 * 圆润柔字：soft rounded digits. Uses luminous pearl tint when floating over dark desk backgrounds.
 */
@Composable
internal fun FluidClock(
    face: FaceTime,
    dateLine: String?,
    weatherLine: String?,
    occasionLine: String?,
    expanded: Boolean,
    animate: Boolean,
    modifier: Modifier = Modifier,
    preview: Boolean = false,
    onOccasionClick: (() -> Unit)? = null,
    transparentBackdrop: Boolean = false,
) {
    val themeFont = rememberThemeFamily(ThemeFont.Fluid)
    val digitColor = if (transparentBackdrop) Color(0xFFF6EEF8) else FluidInk
    val infoColor = if (transparentBackdrop) Color(0xFFE5D7EC) else FluidInk.copy(alpha = 0.8f)
    Box(modifier = modifier) {
        if (!transparentBackdrop) {
            FluidScene(modifier = Modifier.fillMaxSize())
        }
        ClockScaffold(
            face = face,
            dateLine = dateLine,
            weatherLine = weatherLine,
            occasionLine = occasionLine,
            expanded = expanded,
            modifier = Modifier.fillMaxSize(),
            preview = preview,
            meridiemBelow = true,
            infoColor = infoColor,
            onOccasionClick = onOccasionClick,
            compactOverlay = transparentBackdrop,
        ) { stacked, cardWidth, cardHeight, gap ->
            val areaWidth = if (stacked) cardWidth else cardWidth * 2 + gap
            val areaHeight = if (stacked) cardHeight * 2 + gap else cardHeight
            Row(
                modifier = Modifier.requiredSize(areaWidth, areaHeight),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SplitDigits(
                    modifier = Modifier.requiredWidth(areaWidth),
                    hour = face.hourDigits,
                    minute = face.minuteDigits,
                    fontSize = sceneDigitSize(areaWidth, areaHeight),
                    color = digitColor,
                    family = themeFont,
                    style = if (transparentBackdrop) {
                        digitalStyle().copy(
                            shadow = Shadow(color = Color(0x99110D22), offset = Offset(0f, 3f), blurRadius = 16f),
                        )
                    } else {
                        digitalStyle()
                    },
                )
            }
        }
    }
}
