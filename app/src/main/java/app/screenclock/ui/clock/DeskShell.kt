package app.screenclock.ui.clock

import android.content.res.Configuration
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.screenclock.R
import app.screenclock.data.camera.FrontCameraStatus
import app.screenclock.domain.burnin.BurnInPhase
import app.screenclock.domain.desk.DESK_SCALE_MAX
import app.screenclock.domain.desk.DESK_SCALE_MIN
import app.screenclock.domain.desk.DeskBackgroundId
import app.screenclock.domain.desk.DeskConfig
import app.screenclock.domain.desk.DeskPosition
import app.screenclock.domain.desk.DeskWidgetId
import app.screenclock.domain.desk.WeatherWidgetStyle
import app.screenclock.domain.desk.bringToFront
import app.screenclock.domain.desk.deskConfigFromDraftState
import app.screenclock.domain.desk.isAnimated
import app.screenclock.domain.desk.resetOrientationLayout
import app.screenclock.domain.desk.toDraftState
import app.screenclock.domain.desk.withPosition
import app.screenclock.domain.desk.withScale
import app.screenclock.domain.desk.withWidget
import app.screenclock.domain.presence.PresenceState
import app.screenclock.domain.presence.PresenceTimeout
import app.screenclock.domain.presence.presenceDimActive
import app.screenclock.domain.settings.SettingsPage as SettingsSubPage
import app.screenclock.domain.time.ClockThemeId
import app.screenclock.domain.time.ColorwayId
import app.screenclock.domain.time.DatePosition
import app.screenclock.domain.time.DigitSize
import app.screenclock.domain.time.clockContentDescription
import app.screenclock.domain.weather.formatWeatherLine
import app.screenclock.ui.AppIcon
import app.screenclock.ui.AppIconKind
import app.screenclock.ui.FaceBright
import app.screenclock.ui.GlassDarkBorder
import app.screenclock.ui.GlassDarkFill
import app.screenclock.ui.Ink
import app.screenclock.ui.LocalUiPalette
import app.screenclock.ui.desk.DeskBackground
import app.screenclock.ui.desk.DeskWidgetModel
import app.screenclock.ui.desk.DeskWidgets
import app.screenclock.ui.desk.WallpaperHubDialog
import app.screenclock.ui.desk.WallpaperHubStatus
import app.screenclock.ui.desk.deskWidgetTitleRes
import app.screenclock.ui.glassPressable
import app.screenclock.ui.glassSurface
import app.screenclock.ui.rememberAnimatorEnabled
import app.screenclock.ui.toggleScreenOrientation
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private enum class DeskEditorTab { Background, Widgets, Tune }

private val GlimmerGold = Color(0xFFF6D28B)

/**
 * The live GlimmerDesk shell: dynamic ambient background + modular movable/resizable widgets
 * + local presence sensing. Editing keeps a rotation-safe draft and pauses burn-in & dimming.
 */
@OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
@Composable
fun DeskShell(viewModel: ClockViewModel) {
    val chrome by viewModel.chrome.collectAsStateWithLifecycle()
    val introHint by viewModel.introHint.collectAsStateWithLifecycle()
    val clock by viewModel.clock.collectAsStateWithLifecycle()
    val burnIn by viewModel.burnInSession.collectAsStateWithLifecycle()
    val burnInPrefs by viewModel.burnInPrefs.collectAsStateWithLifecycle()
    val occasionLine by viewModel.occasionLine.collectAsStateWithLifecycle()
    val pinnedOccasionId by viewModel.pinnedOccasionId.collectAsStateWithLifecycle()
    val desk by viewModel.desk.collectAsStateWithLifecycle()
    val aiBalance by viewModel.aiBalance.collectAsStateWithLifecycle()
    val presence by viewModel.presence.collectAsStateWithLifecycle()
    val presenceWakeGen by viewModel.presenceWakeGeneration.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = checkNotNull(LocalActivity.current) { "DeskShell must run inside an Activity" }
    val widthClass = calculateWindowSizeClass(activity).widthSizeClass
    val slot = when (widthClass) {
        WindowWidthSizeClass.Compact -> ClockWidth.Compact
        else -> ClockWidth.Expanded
    }

    var editing by rememberSaveable { mutableStateOf(false) }
    var editorTab by rememberSaveable { mutableStateOf(DeskEditorTab.Background) }
    var selectedWidgetName by rememberSaveable { mutableStateOf(DeskWidgetId.Clock.name) }
    var wallpaperHubOpen by rememberSaveable { mutableStateOf(false) }
    var wallpaperStatus by remember { mutableStateOf(WallpaperHubStatus()) }
    var draft by rememberSaveable(
        stateSaver = listSaver(
            save = { config -> config?.toDraftState().orEmpty() },
            restore = { saved -> deskConfigFromDraftState(saved) },
        ),
    ) { mutableStateOf<DeskConfig?>(null) }

    // Synchronize edit state so burn-in screensaver and presence auto-dim never interrupt layout editing.
    DisposableEffect(editing, viewModel) {
        viewModel.setDeskEditing(editing)
        onDispose { viewModel.setDeskEditing(false) }
    }

    val liveDesk = desk
    val activeDesk = draft ?: liveDesk
    val selectedWidget = DeskWidgetId.entries.firstOrNull { it.name == selectedWidgetName && it in activeDesk.widgetOrder }
        ?: activeDesk.widgetOrder.firstOrNull()
        ?: DeskWidgetId.Clock

    val hideAt = chrome.hideAtEpochMillis
    LaunchedEffect(hideAt, chrome.visible, editing) {
        if (!chrome.visible || hideAt == null || editing) return@LaunchedEffect
        val remaining = hideAt - System.currentTimeMillis()
        if (remaining > 0L) delay(remaining)
        viewModel.onChromeTick(System.currentTimeMillis())
    }

    var lastBackAt by remember { mutableLongStateOf(0L) }
    val backAgainText = stringResource(R.string.back_again_to_exit)
    BackHandler {
        val now = System.currentTimeMillis()
        when {
            wallpaperHubOpen -> wallpaperHubOpen = false
            editing -> {
                editing = false
                draft = null
            }
            chrome.visible -> viewModel.onBlankTap(now)
            now - lastBackAt < 2_000L -> activity.finish()
            else -> {
                lastBackAt = now
                Toast.makeText(context, backAgainText, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val face = clock?.face
    val dateLine = clock?.dateLine
    val weatherLine = formatWeatherLine(clock?.weather, showRange = true, city = clock?.cityLabel)
    val description = when {
        face == null -> ""
        else -> clockContentDescription(dateLine, face.spoken, weatherLine, occasionLine)
    }
    val openOccasionLabel = stringResource(R.string.occasion_open)
    val showControlsLabel = stringResource(R.string.show_controls)
    val rotateLabel = stringResource(R.string.rotate_screen)
    val openId = pinnedOccasionId?.takeIf { !occasionLine.isNullOrBlank() }
    val animate = rememberAnimatorEnabled()
    val videoCoversClock = burnIn.phase == BurnInPhase.Running && !burnIn.paused && burnInPrefs.theme.isVideo
    if (clock?.flipSoundEnabled == true && !videoCoversClock && clock?.theme == ClockThemeId.Flip) {
        clock?.flipSoundLevel?.let { FlipSoundEffect(viewModel.displayedMinute, it) }
    }
    val sensingEnabled = clock?.frontCameraEnabled == true
    val cameraStatus = frontCameraPresenceEffect(
        enabled = sensingEnabled,
        timeout = clock?.presenceTimeout ?: PresenceTimeout.Min1,
        wakeGeneration = presenceWakeGen,
        onSnapshot = viewModel::onPresenceSnapshot,
    )
    val presenceVeilAlpha by animateFloatAsState(
        targetValue = if (presenceDimActive(sensingEnabled, clock?.presenceAutoDim != false, presence.state) && !editing) {
            0.52f
        } else {
            0f
        },
        animationSpec = tween(durationMillis = 650),
        label = "presenceVeil",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Ink)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .clipToBounds(),
    ) {
        // Keep dynamic backdrops live during editing so background choices preview in real time.
        DeskBackground(
            desk = activeDesk,
            animate = animate && activeDesk.background.isAnimated(),
            modifier = Modifier.fillMaxSize(),
        )
        BurnInShift(
            phase = burnIn.phase,
            paused = burnIn.paused || editing,
            videoTheme = burnInPrefs.theme,
            anchorMillis = burnIn.anchorMillis,
            expanded = slot == ClockWidth.Expanded,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(viewModel, editing) {
                    detectTapGestures(
                        onPress = {
                            if (editing) return@detectTapGestures
                            val dismiss = viewModel.onBurnInContact()
                            val released = tryAwaitRelease()
                            if (released && !dismiss) {
                                viewModel.onBlankTap(System.currentTimeMillis())
                            }
                        },
                    )
                }
                .semantics(mergeDescendants = true) {
                    contentDescription = description
                    onClick(label = showControlsLabel) {
                        if (!editing) viewModel.onClockActivate(System.currentTimeMillis())
                        true
                    }
                    if (openId != null) {
                        customActions = listOf(
                            CustomAccessibilityAction(openOccasionLabel) {
                                viewModel.openCeremony(openId, fromList = false)
                                true
                            },
                        )
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (face != null) {
                val onMove: ((DeskWidgetId, DeskPosition) -> Unit)? = if (!editing) {
                    null
                } else {
                    { id, position ->
                        selectedWidgetName = id.name
                        draft = (draft ?: liveDesk).withPosition(id, landscape, position)
                    }
                }
                val onResize: ((DeskWidgetId, Float) -> Unit)? = if (!editing) {
                    null
                } else {
                    { id, scale ->
                        selectedWidgetName = id.name
                        draft = (draft ?: liveDesk).withScale(id, landscape, scale)
                    }
                }
                val onSelect: ((DeskWidgetId) -> Unit)? = if (!editing) {
                    null
                } else {
                    { id ->
                        selectedWidgetName = id.name
                        editorTab = DeskEditorTab.Tune
                    }
                }
                DeskWidgets(
                    model = DeskWidgetModel(
                        face = face,
                        dateLine = dateLine,
                        weatherLine = weatherLine,
                        occasionLine = occasionLine,
                        colorway = clock?.colorway ?: ColorwayId.InkBlack,
                        theme = clock?.theme ?: ClockThemeId.Flip,
                        datePosition = clock?.datePosition ?: DatePosition.Above,
                        digitSize = clock?.digitSize ?: DigitSize.Regular,
                        expanded = slot == ClockWidth.Expanded,
                        animate = animate,
                        weatherStyle = activeDesk.weatherStyle,
                        weatherEnabled = clock?.weatherEnabled == true,
                        cityLabel = clock?.cityLabel,
                        aiBalance = aiBalance,
                        clockTransparentBackdrop = activeDesk.clockTransparentBackdrop,
                        dynamicBackground = activeDesk.background.isDynamic,
                        widgetOrder = activeDesk.widgetOrder.filter { id ->
                            when {
                                id == DeskWidgetId.Weather -> editing || clock?.weatherEnabled == true
                                id == DeskWidgetId.AiBalance -> editing || aiBalance.enabled
                                id.isReserved -> editing
                                else -> true
                            }
                        },
                        layouts = DeskWidgetId.entries.mapNotNull { id ->
                            if (id in activeDesk.widgetOrder) {
                                id to activeDesk.layoutOf(id, landscape)
                            } else {
                                null
                            }
                        }.toMap(),
                        landscape = landscape,
                        editing = editing,
                        selectedWidget = if (editing) selectedWidget else null,
                        onSelect = onSelect,
                        onMove = onMove,
                        onResize = onResize,
                        onOccasionClick = if (editing) null else openId?.let { id -> { viewModel.openCeremony(id, fromList = false) } },
                    ),
                    modifier = Modifier.fillMaxSize().clearAndSetSemantics { },
                )
            }
        }
        // Soft ambient veil when presence sensing enters Absent auto-dim mode.
        if (presenceVeilAlpha > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = presenceVeilAlpha)),
            )
        }
        // Minimal presence indicator (hidden while editing so the top bar stays clean).
        if (!editing && cameraStatus != FrontCameraStatus.Off) {
            PresenceStatusBadge(
                cameraStatus = cameraStatus,
                presenceState = presence.state,
                expanded = chrome.visible ||
                    cameraStatus == FrontCameraStatus.PermissionRequired ||
                    cameraStatus == FrontCameraStatus.NoFrontCamera ||
                    cameraStatus == FrontCameraStatus.Unavailable,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 16.dp, top = 16.dp),
            )
        }
        // Top-right rotate button (normal mode) or dedicated top edit bar (editing mode).
        AnimatedVisibility(
            visible = chrome.visible && !editing,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 16.dp, end = 16.dp),
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(140)),
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .background(GlassDarkFill)
                    .border(1.dp, GlassDarkBorder, CircleShape)
                    .glassPressable(onClick = {
                        activity.toggleScreenOrientation(landscape)
                        viewModel.onChromeInteraction(System.currentTimeMillis())
                    })
                    .semantics { contentDescription = rotateLabel },
                contentAlignment = Alignment.Center,
            ) {
                AppIcon(kind = AppIconKind.Rotate, tint = FaceBright, size = 26.dp)
            }
        }
        AnimatedVisibility(
            visible = editing,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .widthIn(max = 600.dp)
                .fillMaxWidth(),
            enter = fadeIn(tween(160)) + slideInVertically(tween(200)) { -it / 2 },
            exit = fadeOut(tween(120)) + slideOutVertically(tween(160)) { -it / 2 },
        ) {
            DeskEditorTopBar(
                landscape = landscape,
                onCancel = {
                    editing = false
                    draft = null
                },
                onRotate = { activity.toggleScreenOrientation(landscape) },
                onResetLayout = {
                    draft = (draft ?: liveDesk).resetOrientationLayout(landscape)
                },
                onSave = {
                    viewModel.saveDesk(draft ?: liveDesk)
                    editing = false
                    draft = null
                },
            )
        }
        // Normal mode: bottom 5-action glass dock. Hidden while editing to free screen canvas!
        AnimatedVisibility(
            visible = chrome.visible && !editing,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 24.dp, end = 24.dp, bottom = 20.dp)
                .widthIn(max = 580.dp)
                .fillMaxWidth(),
            enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 3 },
            exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { it / 3 },
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (introHint) {
                    Text(
                        text = stringResource(R.string.intro_hint),
                        color = FaceBright,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .padding(bottom = 10.dp)
                            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xCC131B2D), Color(0xD90A0F1A)),
                            ),
                        )
                        .glassSurface(
                            corner = 26.dp,
                            fill = GlassDarkFill,
                            border = GlassDarkBorder,
                            elevated = false,
                        ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ChromeAction(
                            icon = AppIconKind.Palette,
                            label = stringResource(R.string.theme),
                            onClick = viewModel::openThemes,
                        )
                        ChromeAction(
                            icon = AppIconKind.Edit,
                            label = stringResource(R.string.desk_edit),
                            onClick = {
                                draft = liveDesk
                                editorTab = DeskEditorTab.Background
                                selectedWidgetName = DeskWidgetId.Clock.name
                                editing = true
                                viewModel.onChromeInteraction(System.currentTimeMillis())
                            },
                        )
                        ChromeAction(
                            icon = AppIconKind.Timer,
                            label = stringResource(R.string.focus),
                            onClick = viewModel::openFocus,
                        )
                        ChromeAction(
                            icon = AppIconKind.Heart,
                            label = stringResource(R.string.occasion),
                            onClick = { viewModel.openOccasions(fromSettings = false) },
                        )
                        ChromeAction(
                            icon = AppIconKind.Sliders,
                            label = stringResource(R.string.settings),
                            onClick = { viewModel.openSettings() },
                        )
                    }
                }
            }
        }
        // Editing mode: sleek compact single-deck tabbed panel at the bottom.
        AnimatedVisibility(
            visible = editing,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .widthIn(max = 600.dp)
                .fillMaxWidth(),
            enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
            exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { it / 2 },
        ) {
            CompactDeskEditorDeck(
                desk = activeDesk,
                tab = editorTab,
                selectedWidget = selectedWidget,
                landscape = landscape,
                weatherEnabled = clock?.weatherEnabled == true,
                aiBalanceConfigured = aiBalance.isConfigured,
                onSelectTab = { editorTab = it },
                onBackground = { background ->
                    draft = (draft ?: liveDesk).copy(background = background)
                },
                onOpenWallpaperHub = {
                    wallpaperStatus = WallpaperHubStatus()
                    wallpaperHubOpen = true
                },
                onToggleWidget = { widget, enabled ->
                    val updated = (draft ?: liveDesk).withWidget(widget, enabled)
                    draft = updated
                    if (enabled) selectedWidgetName = widget.name
                },
                onScaleWidget = { scale ->
                    draft = (draft ?: liveDesk).withScale(selectedWidget, landscape, scale)
                },
                onBringToFront = {
                    draft = (draft ?: liveDesk).bringToFront(selectedWidget, landscape)
                },
                onToggleClockTransparent = { transparent ->
                    draft = (draft ?: liveDesk).copy(clockTransparentBackdrop = transparent)
                },
                onWeatherStyle = { style ->
                    draft = (draft ?: liveDesk).copy(weatherStyle = style)
                },
                onOpenClockStyles = {
                    viewModel.saveDesk(draft ?: liveDesk)
                    editing = false
                    draft = null
                    viewModel.openThemes()
                },
                onOpenWeatherSettings = {
                    viewModel.saveDesk(draft ?: liveDesk)
                    editing = false
                    draft = null
                    viewModel.openSettings(SettingsSubPage.Weather)
                },
                onOpenAiBalanceSettings = {
                    viewModel.saveDesk(draft ?: liveDesk)
                    editing = false
                    draft = null
                    viewModel.openSettings(SettingsSubPage.AiBalance)
                },
                onRefreshAiBalance = viewModel::refreshAiBalance,
            )
        }
        if (wallpaperHubOpen) {
            val active = draft ?: liveDesk
            val appliedMsg = stringResource(R.string.wallpaper_hub_applied)
            val clearedMsg = stringResource(R.string.wallpaper_hub_cleared)
            WallpaperHubDialog(
                desk = active,
                status = wallpaperStatus,
                onPickCurated = { item ->
                    wallpaperStatus = WallpaperHubStatus(busy = true)
                    viewModel.fetchCuratedWallpaper(item) { result ->
                        result.onSuccess { cached ->
                            draft = (draft ?: liveDesk).copy(
                                background = DeskBackgroundId.OnlineWallpaper,
                                onlineWallpaperId = item.id,
                                wallpaperFilePath = cached.filePath,
                                wallpaperIsVideo = cached.isVideo,
                            )
                            wallpaperStatus = WallpaperHubStatus(message = appliedMsg)
                        }.onFailure { err ->
                            wallpaperStatus = WallpaperHubStatus(
                                message = err.message ?: "下载失败",
                                isError = true,
                            )
                        }
                    }
                },
                onImportUrl = { rawUrl ->
                    wallpaperStatus = WallpaperHubStatus(busy = true)
                    viewModel.fetchCustomWallpaperUrl(rawUrl) { result ->
                        result.onSuccess { cached ->
                            draft = (draft ?: liveDesk).copy(
                                background = DeskBackgroundId.CustomMedia,
                                onlineWallpaperId = null,
                                wallpaperFilePath = cached.filePath,
                                wallpaperIsVideo = cached.isVideo,
                            )
                            wallpaperStatus = WallpaperHubStatus(message = appliedMsg)
                        }.onFailure { err ->
                            wallpaperStatus = WallpaperHubStatus(
                                message = err.message ?: "加载链接失败",
                                isError = true,
                            )
                        }
                    }
                },
                onImportLocal = { uri ->
                    wallpaperStatus = WallpaperHubStatus(busy = true)
                    viewModel.importLocalWallpaper(uri) { result ->
                        result.onSuccess { cached ->
                            draft = (draft ?: liveDesk).copy(
                                background = DeskBackgroundId.CustomMedia,
                                onlineWallpaperId = null,
                                wallpaperFilePath = cached.filePath,
                                wallpaperIsVideo = cached.isVideo,
                            )
                            wallpaperStatus = WallpaperHubStatus(message = appliedMsg)
                        }.onFailure { err ->
                            wallpaperStatus = WallpaperHubStatus(
                                message = err.message ?: "导入本地文件失败",
                                isError = true,
                            )
                        }
                    }
                },
                onToggleMotion = { enabled ->
                    draft = (draft ?: liveDesk).copy(wallpaperMotion = enabled)
                },
                onClearCache = {
                    wallpaperStatus = WallpaperHubStatus(busy = true)
                    viewModel.clearWallpaperCache {
                        val current = draft ?: liveDesk
                        if (current.background == DeskBackgroundId.OnlineWallpaper ||
                            current.background == DeskBackgroundId.CustomMedia
                        ) {
                            draft = current.copy(
                                background = DeskBackgroundId.Aurora,
                                onlineWallpaperId = null,
                                wallpaperFilePath = null,
                                wallpaperIsVideo = false,
                            )
                        }
                        wallpaperStatus = WallpaperHubStatus(message = clearedMsg)
                    }
                },
                onDismiss = { wallpaperHubOpen = false },
            )
        }
    }
}

@Composable
private fun DeskEditorTopBar(
    landscape: Boolean,
    onCancel: () -> Unit,
    onRotate: () -> Unit,
    onResetLayout: () -> Unit,
    onSave: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xD90E1526))
            .border(1.dp, GlassDarkBorder, RoundedCornerShape(20.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onCancel) {
            Text(stringResource(R.string.desk_cancel), color = FaceBright.copy(alpha = 0.82f), fontSize = 13.sp)
        }
        Text(
            text = stringResource(if (landscape) R.string.desk_edit_landscape else R.string.desk_edit_portrait),
            color = FaceBright.copy(alpha = 0.65f),
            fontSize = 12.sp,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable(onClick = onRotate),
            contentAlignment = Alignment.Center,
        ) {
            AppIcon(kind = AppIconKind.Rotate, tint = FaceBright.copy(alpha = 0.85f), size = 18.dp)
        }
        TextButton(onClick = onResetLayout) {
            Text(stringResource(R.string.desk_reset_layout), color = FaceBright.copy(alpha = 0.82f), fontSize = 12.5.sp)
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(GlimmerGold)
                .clickable(onClick = onSave)
                .padding(horizontal = 14.dp, vertical = 7.dp),
        ) {
            Text(
                text = stringResource(R.string.desk_save),
                color = Color(0xFF0E1424),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun CompactDeskEditorDeck(
    desk: DeskConfig,
    tab: DeskEditorTab,
    selectedWidget: DeskWidgetId,
    landscape: Boolean,
    weatherEnabled: Boolean,
    aiBalanceConfigured: Boolean,
    onSelectTab: (DeskEditorTab) -> Unit,
    onBackground: (DeskBackgroundId) -> Unit,
    onOpenWallpaperHub: () -> Unit,
    onToggleWidget: (DeskWidgetId, Boolean) -> Unit,
    onScaleWidget: (Float) -> Unit,
    onBringToFront: () -> Unit,
    onToggleClockTransparent: (Boolean) -> Unit,
    onWeatherStyle: (WeatherWidgetStyle) -> Unit,
    onOpenClockStyles: () -> Unit,
    onOpenWeatherSettings: () -> Unit,
    onOpenAiBalanceSettings: () -> Unit,
    onRefreshAiBalance: () -> Unit,
) {
    val selectedLayout = desk.layoutOf(selectedWidget, landscape)
    val selectedScale = selectedLayout.normalizedScale
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xE0101728))
            .border(1.dp, GlassDarkBorder, RoundedCornerShape(22.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Tab selector strip.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(
                DeskEditorTab.Background to R.string.desk_tab_background,
                DeskEditorTab.Widgets to R.string.desk_tab_widgets,
                DeskEditorTab.Tune to R.string.desk_tab_tune,
            ).forEach { (item, labelRes) ->
                val active = tab == item
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (active) GlimmerGold.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
                        .border(
                            width = 1.dp,
                            color = if (active) GlimmerGold.copy(alpha = 0.72f) else Color.Transparent,
                            shape = RoundedCornerShape(12.dp),
                        )
                        .clickable { onSelectTab(item) }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(labelRes),
                        color = if (active) GlimmerGold else FaceBright.copy(alpha = 0.78f),
                        fontSize = 12.5.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }

        when (tab) {
            DeskEditorTab.Background -> {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val items = listOf(
                        BackgroundSwatch(DeskBackgroundId.Portrait, R.string.desk_background_portrait, Color(0xFF2C2338), Color(0xFF10131C)),
                        BackgroundSwatch(DeskBackgroundId.Aurora, R.string.desk_background_aurora, Color(0xFFF4C874), Color(0xFF4CA8D6)),
                        BackgroundSwatch(DeskBackgroundId.Starfield, R.string.desk_background_starfield, Color(0xFF284378), Color(0xFF0A1022)),
                        BackgroundSwatch(DeskBackgroundId.Waves, R.string.desk_background_waves, Color(0xFF56B8F2), Color(0xFF8C7AE6)),
                        BackgroundSwatch(DeskBackgroundId.PixelRain, R.string.desk_background_pixel_rain, Color(0xFFF6C667), Color(0xFF2B2852)),
                        BackgroundSwatch(DeskBackgroundId.NebulaShader, R.string.desk_background_nebula_shader, Color(0xFF7C4DFF), Color(0xFF26C6DA)),
                        BackgroundSwatch(DeskBackgroundId.Tunnel, R.string.desk_background_tunnel, Color(0xFF3E63B5), Color(0xFF0B1120)),
                        BackgroundSwatch(DeskBackgroundId.Glitch, R.string.desk_background_glitch, Color(0xFF2D8B99), Color(0xFF121A2C)),
                        BackgroundSwatch(DeskBackgroundId.Ink, R.string.desk_background_ink, Color(0xFF262A34), Color(0xFF050608)),
                    )
                    items.forEach { swatch ->
                        val selected = desk.background == swatch.id
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) GlimmerGold.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.07f))
                                .border(
                                    width = if (selected) 1.4.dp else 1.dp,
                                    color = if (selected) GlimmerGold else Color.White.copy(alpha = 0.12f),
                                    shape = RoundedCornerShape(14.dp),
                                )
                                .clickable { onBackground(swatch.id) }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(listOf(swatch.a, swatch.b)))
                                    .border(0.8.dp, Color.White.copy(alpha = 0.45f), CircleShape),
                            )
                            Text(
                                text = stringResource(swatch.labelRes),
                                color = if (selected) GlimmerGold else FaceBright,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                    val externalSelected = desk.background == DeskBackgroundId.OnlineWallpaper ||
                        desk.background == DeskBackgroundId.CustomMedia
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (externalSelected) GlimmerGold.copy(alpha = 0.24f) else Color(0x3364B5F6))
                            .border(
                                width = if (externalSelected) 1.4.dp else 1.dp,
                                color = if (externalSelected) GlimmerGold else Color(0x669BE7FF),
                                shape = RoundedCornerShape(14.dp),
                            )
                            .clickable(onClick = onOpenWallpaperHub)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.desk_background_online_hub),
                            color = GlimmerGold,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            DeskEditorTab.Widgets -> {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.desk_section_widgets), color = FaceBright.copy(alpha = 0.6f), fontSize = 11.5.sp)
                    DeskWidgetId.activeWidgets.forEach { widget ->
                        val enabled = desk.widgetOrder.contains(widget)
                        val locked = widget == DeskWidgetId.Clock
                        EditorChip(
                            label = stringResource(deskWidgetTitleRes(widget)),
                            selected = enabled,
                            onClick = { if (!locked) onToggleWidget(widget, !enabled) },
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.desk_section_reserved), color = GlimmerGold.copy(alpha = 0.78f), fontSize = 11.5.sp)
                    DeskWidgetId.reservedWidgets.forEach { widget ->
                        val enabled = desk.widgetOrder.contains(widget)
                        EditorChip(
                            label = stringResource(deskWidgetTitleRes(widget)),
                            selected = enabled,
                            onClick = { onToggleWidget(widget, !enabled) },
                        )
                    }
                }
            }

            DeskEditorTab.Tune -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "${stringResource(deskWidgetTitleRes(selectedWidget))} · ${(selectedScale * 100).roundToInt()}%",
                        color = GlimmerGold,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Slider(
                        value = selectedScale,
                        onValueChange = onScaleWidget,
                        valueRange = DESK_SCALE_MIN..DESK_SCALE_MAX,
                        modifier = Modifier.weight(1f).height(28.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = GlimmerGold,
                            activeTrackColor = GlimmerGold,
                            inactiveTrackColor = Color.White.copy(alpha = 0.18f),
                        ),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    listOf(
                        0.80f to R.string.desk_size_small,
                        1.00f to R.string.desk_size_medium,
                        1.25f to R.string.desk_size_large,
                    ).forEach { (preset, labelRes) ->
                        EditorChip(
                            label = stringResource(labelRes),
                            selected = kotlin.math.abs(selectedScale - preset) < 0.04f,
                            onClick = { onScaleWidget(preset) },
                        )
                    }
                    EditorChip(
                        label = stringResource(R.string.desk_bring_front),
                        selected = false,
                        onClick = onBringToFront,
                    )
                    if (selectedWidget == DeskWidgetId.Clock) {
                        EditorChip(
                            label = stringResource(
                                if (desk.clockTransparentBackdrop) R.string.desk_clock_backdrop_transparent
                                else R.string.desk_clock_backdrop_card,
                            ),
                            selected = desk.clockTransparentBackdrop,
                            onClick = { onToggleClockTransparent(!desk.clockTransparentBackdrop) },
                        )
                        EditorChip(
                            label = stringResource(R.string.desk_quick_clock_style),
                            selected = false,
                            onClick = onOpenClockStyles,
                        )
                    }
                    if (selectedWidget == DeskWidgetId.Weather) {
                        EditorChip(
                            label = stringResource(R.string.desk_weather_line),
                            selected = desk.weatherStyle == WeatherWidgetStyle.Line,
                            onClick = { onWeatherStyle(WeatherWidgetStyle.Line) },
                        )
                        EditorChip(
                            label = stringResource(R.string.desk_weather_card),
                            selected = desk.weatherStyle == WeatherWidgetStyle.Card,
                            onClick = { onWeatherStyle(WeatherWidgetStyle.Card) },
                        )
                        if (!weatherEnabled) {
                            EditorChip(
                                label = stringResource(R.string.desk_quick_weather_enable),
                                selected = true,
                                onClick = onOpenWeatherSettings,
                            )
                        }
                    }
                    if (selectedWidget == DeskWidgetId.AiBalance) {
                        EditorChip(
                            label = stringResource(R.string.desk_quick_ai_balance_config),
                            selected = !aiBalanceConfigured,
                            onClick = onOpenAiBalanceSettings,
                        )
                        if (aiBalanceConfigured) {
                            EditorChip(
                                label = stringResource(R.string.desk_quick_ai_balance_refresh),
                                selected = false,
                                onClick = onRefreshAiBalance,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(11.dp))
            .background(if (selected) GlimmerGold.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.08f))
            .border(
                width = 1.dp,
                color = if (selected) GlimmerGold.copy(alpha = 0.72f) else Color.White.copy(alpha = 0.12f),
                shape = RoundedCornerShape(11.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            color = if (selected) GlimmerGold else FaceBright.copy(alpha = 0.88f),
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        )
    }
}

private data class BackgroundSwatch(
    val id: DeskBackgroundId,
    val labelRes: Int,
    val a: Color,
    val b: Color,
)

@Composable
private fun PresenceStatusBadge(
    cameraStatus: FrontCameraStatus,
    presenceState: PresenceState,
    expanded: Boolean,
    modifier: Modifier = Modifier,
) {
    val dotColor = when {
        cameraStatus == FrontCameraStatus.PermissionRequired ||
            cameraStatus == FrontCameraStatus.NoFrontCamera ||
            cameraStatus == FrontCameraStatus.Unavailable -> Color(0xFFEC5A49)
        cameraStatus == FrontCameraStatus.Starting -> Color(0xFF9BE7FF)
        presenceState == PresenceState.Present -> GlimmerGold
        presenceState == PresenceState.Absent -> Color(0xFF7B95A3)
        presenceState == PresenceState.LowLight -> Color(0xFF8C7AE6)
        else -> Color(0xFF9BE7FF)
    }
    val statusLabel = when (cameraStatus) {
        FrontCameraStatus.Off -> R.string.front_camera
        FrontCameraStatus.PermissionRequired -> R.string.front_camera_clock_permission
        FrontCameraStatus.NoFrontCamera -> R.string.front_camera_missing
        FrontCameraStatus.Starting -> R.string.front_camera_starting
        FrontCameraStatus.Unavailable -> R.string.front_camera_unavailable
        FrontCameraStatus.Streaming -> when (presenceState) {
            PresenceState.Present -> R.string.presence_state_present
            PresenceState.Absent -> R.string.presence_state_absent
            PresenceState.LowLight -> R.string.presence_state_low_light
            PresenceState.Calibrating, PresenceState.Off -> R.string.presence_state_calibrating
        }
    }
    Row(
        modifier = modifier
            .background(
                Color.Black.copy(alpha = if (expanded) 0.72f else 0.36f),
                RoundedCornerShape(14.dp),
            )
            .padding(horizontal = if (expanded) 10.dp else 7.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        if (expanded) {
            Text(
                text = stringResource(statusLabel),
                color = Color.White,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun RowScope.ChromeAction(
    icon: AppIconKind,
    label: String,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(18.dp))
            .glassPressable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppIcon(kind = icon, tint = FaceBright, size = 20.dp)
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = label, color = FaceBright, fontSize = 12.sp, maxLines = 1)
    }
}
