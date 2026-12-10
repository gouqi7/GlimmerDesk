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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.screenclock.R
import app.screenclock.data.camera.FrontCameraStatus
import app.screenclock.domain.burnin.BurnInPhase
import app.screenclock.domain.desk.DeskBackgroundId
import app.screenclock.domain.desk.DeskConfig
import app.screenclock.domain.desk.DeskPosition
import app.screenclock.domain.desk.DeskWidgetId
import app.screenclock.domain.desk.WeatherWidgetStyle
import app.screenclock.domain.desk.deskConfigFromDraftState
import app.screenclock.domain.desk.isAnimated
import app.screenclock.domain.desk.toDraftState
import app.screenclock.domain.desk.withPosition
import app.screenclock.domain.desk.withWidget
import app.screenclock.domain.presence.PresenceState
import app.screenclock.domain.presence.PresenceTimeout
import app.screenclock.domain.presence.presenceDimActive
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
import kotlinx.coroutines.delay

/**
 * The live GlimmerDesk shell: dynamic ambient background + modular movable widgets + local presence sensing.
 * Editing keeps a rotation-safe draft and only persists when the user taps Save.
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
    var wallpaperHubOpen by rememberSaveable { mutableStateOf(false) }
    var wallpaperStatus by remember { mutableStateOf(WallpaperHubStatus()) }
    var draft by rememberSaveable(
        stateSaver = listSaver(
            save = { config -> config?.toDraftState().orEmpty() },
            restore = { saved -> deskConfigFromDraftState(saved) },
        ),
    ) { mutableStateOf<DeskConfig?>(null) }

    val chromeVisible = chrome.visible || editing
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

    val liveDesk = desk
    val activeDesk = draft ?: liveDesk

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
        DeskBackground(
            desk = activeDesk,
            animate = animate && activeDesk.background.isAnimated() && !editing,
            modifier = Modifier.fillMaxSize(),
        )
        BurnInShift(
            phase = burnIn.phase,
            paused = burnIn.paused,
            videoTheme = burnInPrefs.theme,
            anchorMillis = burnIn.anchorMillis,
            expanded = slot == ClockWidth.Expanded,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(viewModel) {
                    detectTapGestures(
                        onPress = {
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
                        viewModel.onClockActivate(System.currentTimeMillis())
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
                        draft = (draft ?: liveDesk).withPosition(id, landscape, position)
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
                        cityLabel = clock?.cityLabel,
                        widgetOrder = activeDesk.widgetOrder.filter { id ->
                            when {
                                id == DeskWidgetId.Weather -> editing || clock?.weatherEnabled == true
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
                        onMove = onMove,
                        onOccasionClick = openId?.let { id -> { viewModel.openCeremony(id, fromList = false) } },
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
        // Minimal presence indicator: full pill on error or when controls are shown; subtle glimmer dot at rest.
        if (cameraStatus != FrontCameraStatus.Off) {
            PresenceStatusBadge(
                cameraStatus = cameraStatus,
                presenceState = presence.state,
                expanded = chromeVisible ||
                    cameraStatus == FrontCameraStatus.PermissionRequired ||
                    cameraStatus == FrontCameraStatus.NoFrontCamera ||
                    cameraStatus == FrontCameraStatus.Unavailable,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 16.dp, top = 16.dp),
            )
        }
        AnimatedVisibility(
            visible = chromeVisible,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 16.dp, end = 16.dp),
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(140)),
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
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
                AppIcon(kind = AppIconKind.Rotate, tint = FaceBright, size = 28.dp)
            }
        }
        AnimatedVisibility(
            visible = chromeVisible,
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
                            label = stringResource(if (editing) R.string.desk_edit_done else R.string.desk_edit),
                            onClick = {
                                if (editing) {
                                    editing = false
                                    draft = null
                                } else {
                                    draft = liveDesk
                                    editing = true
                                }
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
                            onClick = viewModel::openSettings,
                        )
                    }
                }
                if (editing) {
                    DeskEditorBar(
                        desk = draft ?: liveDesk,
                        onBackground = { background ->
                            draft = (draft ?: liveDesk).copy(background = background)
                        },
                        onOpenWallpaperHub = {
                            wallpaperStatus = WallpaperHubStatus()
                            wallpaperHubOpen = true
                        },
                        onWeatherStyle = { style ->
                            draft = (draft ?: liveDesk).copy(weatherStyle = style)
                        },
                        onToggleWidget = { widget, enabled ->
                            draft = (draft ?: liveDesk).withWidget(widget, enabled)
                        },
                        onReset = {
                            draft = DeskConfig()
                        },
                        onSave = {
                            viewModel.saveDesk(draft ?: liveDesk)
                            editing = false
                            draft = null
                        },
                    )
                }
            }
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
        presenceState == PresenceState.Present -> Color(0xFFF6D28B)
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
            .padding(horizontal = if (expanded) 10.dp else 7.dp, vertical = if (expanded) 6.dp else 6.dp),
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
private fun DeskEditorBar(
    desk: DeskConfig,
    onBackground: (DeskBackgroundId) -> Unit,
    onOpenWallpaperHub: () -> Unit,
    onWeatherStyle: (WeatherWidgetStyle) -> Unit,
    onToggleWidget: (DeskWidgetId, Boolean) -> Unit,
    onReset: () -> Unit,
    onSave: () -> Unit,
) {
    val palette = LocalUiPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(palette.tile.copy(alpha = 0.94f))
            .border(1.dp, palette.tileBorder, RoundedCornerShape(22.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.desk_edit),
                color = palette.on,
                fontSize = 14.sp,
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onReset) {
                Text(stringResource(R.string.desk_reset), color = palette.on2, fontSize = 13.sp)
            }
            TextButton(onClick = onSave) {
                Text(stringResource(R.string.desk_save), color = palette.accent, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.desk_section_background), color = palette.on2, fontSize = 12.sp)
            listOf(
                DeskBackgroundId.Portrait to stringResource(R.string.desk_background_portrait),
                DeskBackgroundId.Aurora to stringResource(R.string.desk_background_aurora),
                DeskBackgroundId.Starfield to stringResource(R.string.desk_background_starfield),
                DeskBackgroundId.Waves to stringResource(R.string.desk_background_waves),
                DeskBackgroundId.PixelRain to stringResource(R.string.desk_background_pixel_rain),
                DeskBackgroundId.NebulaShader to stringResource(R.string.desk_background_nebula_shader),
                DeskBackgroundId.Tunnel to stringResource(R.string.desk_background_tunnel),
                DeskBackgroundId.Glitch to stringResource(R.string.desk_background_glitch),
                DeskBackgroundId.Ink to stringResource(R.string.desk_background_ink),
            ).forEach { (background, label) ->
                val selected = desk.background == background
                TextButton(
                    onClick = { onBackground(background) },
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (selected) palette.accentSoft.copy(alpha = 0.35f) else Color.Transparent,
                        ),
                ) { Text(label, color = palette.on, fontSize = 12.sp) }
            }
            val externalSelected = desk.background == DeskBackgroundId.OnlineWallpaper ||
                desk.background == DeskBackgroundId.CustomMedia
            TextButton(
                onClick = onOpenWallpaperHub,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (externalSelected) palette.accentSoft.copy(alpha = 0.38f) else palette.field,
                    ),
            ) {
                Text(
                    text = stringResource(R.string.desk_background_online_hub),
                    color = palette.accent,
                    fontSize = 12.sp,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.desk_section_widgets), color = palette.on2, fontSize = 12.sp)
            DeskWidgetId.activeWidgets.forEach { widget ->
                val enabled = desk.widgetOrder.contains(widget)
                TextButton(
                    onClick = { onToggleWidget(widget, !enabled) },
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (enabled) palette.accentSoft.copy(alpha = 0.35f) else Color.Transparent,
                        ),
                ) { Text(stringResource(deskWidgetTitleRes(widget)), color = palette.on, fontSize = 12.sp) }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.desk_section_reserved), color = palette.on2, fontSize = 12.sp)
            DeskWidgetId.reservedWidgets.forEach { widget ->
                val enabled = desk.widgetOrder.contains(widget)
                TextButton(
                    onClick = { onToggleWidget(widget, !enabled) },
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (enabled) palette.accentSoft.copy(alpha = 0.28f) else Color.Transparent,
                        ),
                ) { Text(stringResource(deskWidgetTitleRes(widget)), color = palette.on, fontSize = 12.sp) }
            }
        }
        if (desk.widgetOrder.contains(DeskWidgetId.Weather)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.desk_weather_style), color = palette.on2, fontSize = 12.sp)
                listOf(
                    WeatherWidgetStyle.Line to stringResource(R.string.desk_weather_line),
                    WeatherWidgetStyle.Card to stringResource(R.string.desk_weather_card),
                ).forEach { (style, label) ->
                    val selected = desk.weatherStyle == style
                    TextButton(
                        onClick = { onWeatherStyle(style) },
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) palette.accentSoft.copy(alpha = 0.35f) else Color.Transparent,
                            ),
                    ) { Text(label, color = palette.on, fontSize = 12.sp) }
                }
            }
        }
        Text(
            text = stringResource(R.string.desk_drag_hint),
            color = palette.on3,
            fontSize = 12.sp,
        )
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
