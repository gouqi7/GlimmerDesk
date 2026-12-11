package app.screenclock.ui.theme.digital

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
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import app.screenclock.domain.time.FaceTime
import app.screenclock.ui.SceneLight
import app.screenclock.ui.theme.ClockScaffold
import app.screenclock.ui.theme.SplitDigits
import app.screenclock.ui.theme.ThemeFont
import app.screenclock.ui.theme.rememberThemeFamily
import app.screenclock.ui.theme.scene.DuskLakeScene
import app.screenclock.ui.theme.scene.sceneDigitSize

private val DigitTint = Color(0xFFF4F0EA)

/**
 * 简约数字：thin modern digits with soft shadow.
 * Draws only the clock face when [transparentBackdrop] is true so desk backgrounds show cleanly behind it.
 */
@Composable
internal fun DigitalClock(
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
    val themeFont = rememberThemeFamily(ThemeFont.Digital)
    Box(modifier = modifier) {
        if (!transparentBackdrop) {
            DuskLakeScene(modifier = Modifier.fillMaxSize())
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
            infoColor = SceneLight.copy(alpha = 0.82f),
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
                    color = DigitTint,
                    family = themeFont,
                    style = digitalStyle().copy(
                        shadow = Shadow(color = Color(0xBB091224), offset = Offset(0f, 3f), blurRadius = 18f),
                    ),
                )
            }
        }
    }
}

internal fun digitalStyle() = androidx.compose.ui.text.TextStyle(
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.Both,
    ),
)
