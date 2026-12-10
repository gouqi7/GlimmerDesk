package app.screenclock.ui.clock

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.screenclock.R
import app.screenclock.domain.settings.settingsIsShort
import app.screenclock.domain.time.ClockThemeId
import app.screenclock.ui.AppIconKind
import app.screenclock.ui.IconBox
import app.screenclock.ui.LocalUiPalette
import app.screenclock.ui.PageTitle
import app.screenclock.ui.settings.SettingsUi
import app.screenclock.ui.settings.ThemeGrid
import app.screenclock.ui.settings.rememberThemePreviewStage

@Composable
internal fun ThemePickerPage(viewModel: ClockViewModel) {
    val clock by viewModel.clock.collectAsStateWithLifecycle()
    val ui = clock?.let {
        SettingsUi(
            face = it.face,
            dateLine = it.dateLine,
            theme = it.theme,
            colorway = it.colorway,
            datePosition = it.datePosition,
            digitSize = it.digitSize,
        )
    } ?: SettingsUi()
    ThemePicker(ui, onBack = viewModel::closeThemes, onSelect = viewModel::applyClockTheme)
}

@Composable
internal fun ThemePicker(ui: SettingsUi, onBack: () -> Unit, onSelect: (ClockThemeId) -> Unit) {
    BackHandler(onBack = onBack)
    val palette = LocalUiPalette.current
    val short = settingsIsShort(LocalConfiguration.current.screenHeightDp.toFloat())
    val readyCount = rememberThemePreviewStage()
    Box(Modifier.fillMaxSize().background(palette.backdropMid).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Column(
            Modifier.align(Alignment.TopCenter).widthIn(max = 780.dp).fillMaxSize().padding(horizontal = 16.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconBox(AppIconKind.Back, stringResource(R.string.back), onClick = onBack)
                PageTitle(stringResource(R.string.theme_picker_title))
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.theme_picker_hint), color = palette.on2, fontSize = 14.sp)
                Spacer(Modifier.height(12.dp))
                ThemeGrid(ui, palette, onTheme = onSelect, readyCount = readyCount, short = short)
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}
