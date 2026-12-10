package app.screenclock.ui.theme.weather

import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One weather line without owning its placement; the desk decides scale and card styling. */
@Composable
internal fun WeatherLine(
    text: String?,
    color: Color,
    maxWidth: Dp = 320.dp,
    size: TextUnit = 14.sp,
) {
    if (text.isNullOrBlank()) return
    Text(
        text = text,
        color = color,
        fontSize = size,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.widthIn(max = maxWidth),
    )
}
