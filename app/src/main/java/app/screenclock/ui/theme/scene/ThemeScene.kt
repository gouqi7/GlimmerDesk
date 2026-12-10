package app.screenclock.ui.theme.scene

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.screenclock.domain.time.ClockThemeId
import app.screenclock.ui.FlipBackdrop
import app.screenclock.ui.Ink

/**
 * The drawn backdrop of a clock style, without its digits.
 */
@Composable
internal fun ThemeScene(theme: ClockThemeId, modifier: Modifier = Modifier) {
    when (theme) {
        ClockThemeId.Digital -> DuskLakeScene(modifier)
        ClockThemeId.Analog -> MountainScene(modifier)
        ClockThemeId.Earth -> EarthScene(modifier)
        ClockThemeId.Fluid -> FluidScene(modifier)
        ClockThemeId.Neon -> NeonScene(modifier)
        ClockThemeId.Minimal -> Box(modifier.background(Ink))
        ClockThemeId.Flip -> Box(modifier.background(FlipBackdrop))
        ClockThemeId.Tube -> Box(modifier.background(Ink))
    }
}
