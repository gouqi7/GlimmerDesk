package app.screenclock.ui.clock

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.format.DateFormat
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.screenclock.R
import app.screenclock.controller.AiBalanceController
import app.screenclock.controller.AiBalancePanel
import app.screenclock.controller.BurnInController
import app.screenclock.controller.CeremonyExit
import app.screenclock.controller.ClockFaceController
import app.screenclock.controller.ClockTime
import app.screenclock.controller.ClockUiState
import app.screenclock.controller.FocusController
import app.screenclock.controller.FocusEvent
import app.screenclock.controller.FocusUi
import app.screenclock.controller.OccasionController
import app.screenclock.controller.OccasionDraftStatus
import app.screenclock.controller.SystemClockTime
import app.screenclock.controller.WeatherController
import app.screenclock.controller.WeatherPanel
import app.screenclock.controller.launchPersisting
import app.screenclock.data.ai.AiBalanceRepository
import app.screenclock.data.bedside.BedsideRepository
import app.screenclock.data.burnin.BurnInRepository
import app.screenclock.data.desk.DeskRepository
import app.screenclock.data.desk.WallpaperStorage
import app.screenclock.data.focus.FocusRepository
import app.screenclock.data.occasion.OccasionRepository
import app.screenclock.data.occasion.SixTailCalendar
import app.screenclock.data.settings.AppearanceRepository
import app.screenclock.data.settings.CeremonyLookRepository
import app.screenclock.data.settings.IntroHintRepository
import app.screenclock.data.settings.SettingsRepository
import app.screenclock.data.weather.AndroidCoarseLocator
import app.screenclock.data.weather.OpenMeteoClient
import app.screenclock.data.weather.WeatherRepository
import app.screenclock.domain.ai.AiBalancePreferences
import app.screenclock.domain.appearance.AppearanceTone
import app.screenclock.domain.bedside.BedsidePreferences
import app.screenclock.domain.burnin.BurnInClock
import app.screenclock.domain.burnin.BurnInPreferences
import app.screenclock.domain.burnin.ScreensaverTheme
import app.screenclock.domain.desk.CuratedWallpaper
import app.screenclock.domain.desk.DeskConfig
import app.screenclock.domain.desk.DeskWidgetId
import app.screenclock.domain.desk.withWidget
import app.screenclock.domain.focus.FocusMode
import app.screenclock.domain.occasion.CeremonyFace
import app.screenclock.domain.occasion.CeremonyLook
import app.screenclock.domain.occasion.CeremonyStyle
import app.screenclock.domain.occasion.OccasionDraft
import app.screenclock.domain.occasion.OccasionRow
import app.screenclock.domain.presence.PresenceSnapshot
import app.screenclock.domain.presence.PresenceTimeout
import app.screenclock.domain.settings.SettingsPage as SettingsSubPage
import app.screenclock.domain.time.ClockThemeId
import app.screenclock.domain.time.ColorwayId
import app.screenclock.domain.time.DatePosition
import app.screenclock.domain.time.DigitSize
import app.screenclock.domain.time.FlipSoundLevel
import app.screenclock.domain.time.HourMode
import app.screenclock.domain.weather.CityCandidate
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AppDestination {
    Clock,
    Themes,
    Settings,
    Focus,
    Occasions,
    Ceremony,
}

/**
 * The GlimmerDesk app shell. Owns navigation, Android glue, desk layout, presence snapshot,
 * and delegates feature domains to dedicated controllers.
 */
class ClockViewModel(application: Application) : AndroidViewModel(application) {
    private val time: ClockTime = SystemClockTime
    private val settingsRepository = SettingsRepository(application)
    private val deskRepository = DeskRepository(application)
    private val wallpaperStorage = WallpaperStorage(application)
    private val introHintStore = IntroHintRepository(application)
    private val ceremonyLookStore = CeremonyLookRepository(application)
    private val appearanceStore = AppearanceRepository(application)

    private val weatherStore = WeatherRepository(application)
    private val weatherController = WeatherController(
        scope = viewModelScope,
        store = weatherStore,
        source = OpenMeteoClient(),
        locator = AndroidCoarseLocator(application),
        time = time,
    )
    private val aiBalanceController = AiBalanceController(
        scope = viewModelScope,
        store = AiBalanceRepository(application),
        time = time,
    )

    /** The saved Caiyun token; the settings field keeps its value across visits. */
    val caiyunToken: StateFlow<String?> = weatherStore.weather
        .map { it.caiyunToken }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val faceController = ClockFaceController(
        scope = viewModelScope,
        settings = settingsRepository,
        weather = weatherStore,
        time = time,
        systemIs24HourNow = { DateFormat.is24HourFormat(application) },
        onMinute = {
            weatherController.refreshIfNeeded()
            aiBalanceController.refreshIfNeeded()
        },
    )
    private val occasionController = OccasionController(
        scope = viewModelScope,
        store = OccasionRepository(application.filesDir),
        calendar = SixTailCalendar,
        minutes = faceController.minute,
    )
    private val focusController = FocusController(
        scope = viewModelScope,
        store = FocusRepository(application),
        time = time,
    )
    private val burnInController = BurnInController(
        scope = viewModelScope,
        burnInStore = BurnInRepository(application),
        bedsideStore = BedsideRepository(application),
        time = time,
    )

    private val chromeState = MutableStateFlow(ChromeState())
    val chrome: StateFlow<ChromeState> = chromeState.asStateFlow()

    private val introHintState = MutableStateFlow(false)

    /** True only on the first launch, while the control layer is still showing. */
    val introHint: StateFlow<Boolean> = introHintState.asStateFlow()

    private val destinationState = MutableStateFlow(AppDestination.Clock)
    val destination: StateFlow<AppDestination> = destinationState.asStateFlow()

    private val settingsStartPageState = MutableStateFlow(SettingsSubPage.Home)
    val settingsStartPage: StateFlow<SettingsSubPage> = settingsStartPageState.asStateFlow()

    private val deskEditingState = MutableStateFlow(false)
    /** True while the user is editing the desk; pauses burn-in and presence auto-dim. */
    val deskEditing: StateFlow<Boolean> = deskEditingState.asStateFlow()

    private val wallClockGenerationState = MutableStateFlow(0)
    val wallClockGeneration: StateFlow<Int> = wallClockGenerationState.asStateFlow()

    private var occasionsFromSettings = false

    val clock: StateFlow<ClockUiState?> = faceController.clock
    internal val displayedMinute = faceController.minute
    val minuteOfDay: StateFlow<Int> = faceController.minuteOfDay
    val weatherPanel: StateFlow<WeatherPanel> = weatherController.panel
    val aiBalance: StateFlow<AiBalancePreferences> = aiBalanceController.prefs
    val aiBalancePanel: StateFlow<AiBalancePanel> = aiBalanceController.panel
    val burnInPrefs: StateFlow<BurnInPreferences> = burnInController.burnInPrefs
    val bedside: StateFlow<BedsidePreferences> = burnInController.bedside
    val plugged: StateFlow<Boolean> = burnInController.plugged
    val burnInSession: StateFlow<BurnInClock> = burnInController.burnInSession
    val focus: StateFlow<FocusUi> = focusController.state
    val occasionRows: StateFlow<List<OccasionRow>> = occasionController.occasionRows

    /** The design of the countdown page. */
    val ceremonyLook: StateFlow<CeremonyLook> = ceremonyLookStore.look
        .stateIn(viewModelScope, SharingStarted.Eagerly, CeremonyLook())

    /** The light/dark choice shared by every management page. */
    val appearanceTone: StateFlow<AppearanceTone> = appearanceStore.tone
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppearanceTone.FollowSystem)

    fun setCeremonyStyle(style: CeremonyStyle) {
        viewModelScope.launchPersisting { ceremonyLookStore.setStyle(style) }
    }

    fun setAutoPlaySeconds(seconds: Int) {
        viewModelScope.launchPersisting { ceremonyLookStore.setAutoPlaySeconds(seconds) }
    }

    /** The app-wide light/dark choice; the countdown and focus pages read it too. */
    fun setAppearanceTone(tone: AppearanceTone) {
        viewModelScope.launchPersisting { appearanceStore.setTone(tone) }
    }

    val occasionLine: StateFlow<String?> = occasionController.occasionLine
    val leapMonths: StateFlow<Set<Int>> = occasionController.leapMonths
    val pinnedOccasionId: StateFlow<String?> = occasionController.pinnedOccasionId

    /** The modular desk layout; editing writes a whole draft at once. */
    val desk: StateFlow<DeskConfig> = deskRepository.desk
        .stateIn(viewModelScope, SharingStarted.Eagerly, DeskConfig())

    private val presenceState = MutableStateFlow(PresenceSnapshot())
    /** Latest local presence sensing snapshot shared across dimming and future companion widgets. */
    val presence: StateFlow<PresenceSnapshot> = presenceState.asStateFlow()

    private val presenceWakeState = MutableStateFlow(0)
    internal val presenceWakeGeneration: StateFlow<Int> = presenceWakeState.asStateFlow()

    fun onPresenceSnapshot(snapshot: PresenceSnapshot) {
        presenceState.value = snapshot
    }

    fun onUserPresenceWake() {
        presenceWakeState.value = presenceWakeState.value + 1
    }

    fun setDeskEditing(editing: Boolean) {
        if (deskEditingState.value == editing) return
        deskEditingState.value = editing
        if (editing) {
            onUserPresenceWake()
            burnInController.onContact()
            burnInController.setPagePaused(true)
        } else if (destinationState.value == AppDestination.Clock) {
            burnInController.setPagePaused(false)
        }
    }

    fun saveDesk(config: DeskConfig) {
        viewModelScope.launchPersisting { deskRepository.saveDesk(config) }
    }

    fun fetchCuratedWallpaper(
        item: CuratedWallpaper,
        onResult: (Result<app.screenclock.data.desk.CachedWallpaper>) -> Unit,
    ) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { wallpaperStorage.fetchCurated(item) }
            onResult(result)
        }
    }

    fun fetchCustomWallpaperUrl(
        rawUrl: String,
        onResult: (Result<app.screenclock.data.desk.CachedWallpaper>) -> Unit,
    ) {
        val protectedPath = desk.value.wallpaperFilePath
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { wallpaperStorage.fetchCustomUrl(rawUrl, protectedPath) }
            onResult(result)
        }
    }

    fun importLocalWallpaper(
        uri: Uri,
        onResult: (Result<app.screenclock.data.desk.CachedWallpaper>) -> Unit,
    ) {
        val protectedPath = desk.value.wallpaperFilePath
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { wallpaperStorage.importLocalUri(uri, protectedPath) }
            onResult(result)
        }
    }

    fun clearWallpaperCache(onDone: () -> Unit) {
        val protectedPath = desk.value.wallpaperFilePath
        viewModelScope.launch {
            withContext(Dispatchers.IO) { wallpaperStorage.clearCache(protectedPath) }
            onDone()
        }
    }

    init {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                faceController.notifyTimeChanged()
            }
        }
        application.contentResolver.registerContentObserver(
            Settings.System.getUriFor(Settings.System.TIME_12_24),
            false,
            observer,
        )
        addCloseable {
            application.contentResolver.unregisterContentObserver(observer)
        }
        watchBattery(application)
        viewModelScope.launch {
            if (introHintStore.seen.first()) return@launch
            faceController.clock.first { it != null }
            if (destinationState.value != AppDestination.Clock) return@launch
            introHintState.value = true
            chromeState.value = ChromeState(
                visible = true,
                hideAtEpochMillis = System.currentTimeMillis() + INTRO_HINT_MILLIS,
            )
            launchPersisting { introHintStore.markSeen() }
        }
        viewModelScope.launch {
            chromeState.collect { if (!it.visible) introHintState.value = false }
        }
        viewModelScope.launch {
            occasionController.saveFailed.collect {
                val app = getApplication<Application>()
                Toast.makeText(app, app.getString(R.string.occasion_save_failed), Toast.LENGTH_SHORT).show()
            }
        }
        viewModelScope.launch {
            focusController.events.collect { event ->
                when (event) {
                    FocusEvent.PersistFailed -> {
                        val app = getApplication<Application>()
                        Toast.makeText(app, app.getString(R.string.focus_persist_failed), Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun watchBattery(app: Application) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                burnInController.setPlugged(isPlugged(intent))
            }
        }
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val sticky = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            app.registerReceiver(receiver, filter)
        }
        burnInController.setPlugged(isPlugged(sticky))
        addCloseable { app.unregisterReceiver(receiver) }
    }

    private fun isPlugged(intent: Intent?): Boolean {
        if (intent == null) return false
        return intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
    }

    fun onBurnInContact(): Boolean {
        onUserPresenceWake()
        return burnInController.onContact()
    }

    private fun chromeHideAfterMillis(): Long {
        val app = getApplication<Application>()
        val base = ChromeState.HIDE_AFTER_MILLIS
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return base
        val manager = app.getSystemService(AccessibilityManager::class.java) ?: return base
        val recommended = manager.getRecommendedTimeoutMillis(
            base.toInt(),
            AccessibilityManager.FLAG_CONTENT_CONTROLS,
        )
        return maxOf(base, recommended.toLong())
    }

    fun onBlankTap(nowEpochMillis: Long) {
        onUserPresenceWake()
        chromeState.value = chromeState.value.onBlankTap(nowEpochMillis, chromeHideAfterMillis())
    }

    fun onClockActivate(nowEpochMillis: Long) {
        val dismiss = onBurnInContact()
        if (!dismiss) onBlankTap(nowEpochMillis)
    }

    fun onChromeTick(nowEpochMillis: Long) {
        chromeState.value = chromeState.value.after(nowEpochMillis)
    }

    fun onChromeInteraction(nowEpochMillis: Long) {
        onUserPresenceWake()
        burnInController.onContact()
        chromeState.value = chromeState.value.onInteraction(nowEpochMillis, chromeHideAfterMillis())
    }

    fun openThemes() {
        burnInController.onContact()
        burnInController.setPagePaused(true)
        chromeState.value = ChromeState()
        destinationState.value = AppDestination.Themes
    }

    fun closeThemes() = leaveBlockingPage()

    fun applyClockTheme(theme: ClockThemeId) {
        val source = destinationState.value
        viewModelScope.launch {
            if (saveTheme(theme) && destinationState.value == source) closeThemes()
        }
    }

    fun openSettings(initialPage: SettingsSubPage = SettingsSubPage.Home) {
        setDeskEditing(false)
        settingsStartPageState.value = initialPage
        burnInController.onContact()
        burnInController.setPagePaused(true)
        chromeState.value = ChromeState()
        destinationState.value = AppDestination.Settings
    }

    fun closeSettings() {
        settingsStartPageState.value = SettingsSubPage.Home
        leaveBlockingPage()
    }

    fun openFocus() {
        burnInController.onContact()
        burnInController.setPagePaused(true)
        chromeState.value = ChromeState()
        destinationState.value = AppDestination.Focus
    }

    fun closeFocus() {
        leaveBlockingPage()
    }

    fun selectFocusMode(mode: FocusMode) = focusController.selectMode(mode)

    fun setFocusCustomMinutes(minutes: Int) = focusController.setCustomMinutes(minutes)

    fun toggleFocus() = focusController.toggle()

    fun resetFocus() = focusController.reset()

    fun skipFocus() = focusController.skip()

    fun openOccasions(fromSettings: Boolean) {
        burnInController.onContact()
        occasionsFromSettings = fromSettings
        burnInController.setPagePaused(true)
        chromeState.value = ChromeState()
        destinationState.value = AppDestination.Occasions
    }

    fun closeOccasions() {
        if (occasionsFromSettings) {
            destinationState.value = AppDestination.Settings
        } else {
            leaveBlockingPage()
        }
    }

    private val ceremonyStepState = MutableStateFlow(0)

    val ceremonyStep: StateFlow<Int> = ceremonyStepState

    fun openCeremony(id: String, fromList: Boolean) {
        if (!occasionController.openCeremony(id, fromList)) return
        burnInController.setPagePaused(true)
        chromeState.value = ChromeState()
        destinationState.value = AppDestination.Ceremony
    }

    fun openCeremonySequence(fromList: Boolean) {
        if (!occasionController.openCeremonySequence(fromList)) return
        ceremonyStepState.value++
        burnInController.setPagePaused(true)
        chromeState.value = ChromeState()
        destinationState.value = AppDestination.Ceremony
    }

    fun advanceCeremony() {
        if (occasionController.advanceCeremony()) ceremonyStepState.value++
    }

    fun ceremonyPosition(): Pair<Int, Int>? = occasionController.ceremonyPosition()

    fun ceremonyHasNext(): Boolean = occasionController.ceremonyHasNext()

    fun closeCeremony() {
        when (occasionController.closeCeremony()) {
            CeremonyExit.Occasions -> destinationState.value = AppDestination.Occasions
            CeremonyExit.Clock -> leaveBlockingPage()
        }
    }

    fun ceremonyNow(now: LocalDateTime): CeremonyFace? = occasionController.ceremonyNow(now)

    fun ceremonyDate(): LocalDate? = occasionController.ceremonyDate()

    fun occasionDraftStatus(draft: OccasionDraft, editing: Boolean = false): OccasionDraftStatus =
        occasionController.occasionDraftStatus(draft, editing)

    fun occasionDraftOf(id: String): OccasionDraft? = occasionController.occasionDraftOf(id)

    fun updateOccasion(id: String, draft: OccasionDraft): Boolean = occasionController.updateOccasion(id, draft)

    fun addOccasion(draft: OccasionDraft): Boolean = occasionController.addOccasion(draft)

    fun deleteOccasion(id: String) = occasionController.deleteOccasion(id)

    fun pinOccasion(id: String) = occasionController.pinOccasion(id)

    fun unpinOccasion(id: String) = occasionController.unpinOccasion(id)

    fun setBurnInHostHidden(hidden: Boolean) = burnInController.setHostHidden(hidden)

    fun setBurnInEnabled(enabled: Boolean) = burnInController.setEnabled(enabled)

    fun setBurnInTheme(theme: ScreensaverTheme) = burnInController.setTheme(theme)

    fun setBurnInIdleMillis(idleMillis: Long) = burnInController.setIdleMillis(idleMillis)

    fun setBurnInRunMillis(runMillis: Long) = burnInController.setRunMillis(runMillis)

    fun setNightDimEnabled(enabled: Boolean) = burnInController.setNightDimEnabled(enabled)

    fun setNightStartHour(hour: Int) = burnInController.setNightStartHour(hour)

    fun setNightEndHour(hour: Int) = burnInController.setNightEndHour(hour)

    fun setNightWarmEnabled(enabled: Boolean) = burnInController.setNightWarmEnabled(enabled)

    fun setChargeKeepAwake(enabled: Boolean) = burnInController.setChargeKeepAwake(enabled)

    fun onTimeChanged() {
        faceController.notifyTimeChanged()
        focusController.refresh()
        wallClockGenerationState.value = wallClockGenerationState.value + 1
    }

    fun setWeatherForeground(visible: Boolean) {
        weatherController.setForeground(visible)
        aiBalanceController.setForeground(visible)
    }

    fun onForeground() {
        onTimeChanged()
        weatherController.notifyForeground()
        aiBalanceController.refreshIfNeeded()
    }

    fun setHourMode(mode: HourMode) {
        viewModelScope.launchPersisting { settingsRepository.setHourMode(mode) }
    }

    fun setShowDate(show: Boolean) {
        viewModelScope.launchPersisting { settingsRepository.setShowDate(show) }
    }

    fun setShowYear(show: Boolean) {
        viewModelScope.launchPersisting { settingsRepository.setShowYear(show) }
    }

    fun setShowWeekday(show: Boolean) {
        viewModelScope.launchPersisting { settingsRepository.setShowWeekday(show) }
    }

    fun setShowLunarDate(show: Boolean) {
        viewModelScope.launchPersisting { settingsRepository.setShowLunarDate(show) }
    }

    fun setShowHoliday(show: Boolean) {
        viewModelScope.launchPersisting { settingsRepository.setShowHoliday(show) }
    }

    fun setTheme(theme: ClockThemeId) {
        viewModelScope.launch { saveTheme(theme) }
    }

    private suspend fun saveTheme(theme: ClockThemeId): Boolean = try {
        settingsRepository.setTheme(theme)
        true
    } catch (_: IOException) {
        val app = getApplication<Application>()
        Toast.makeText(app, app.getString(R.string.theme_save_failed), Toast.LENGTH_SHORT).show()
        false
    }

    fun setColorway(colorway: ColorwayId) {
        viewModelScope.launchPersisting { settingsRepository.setColorway(colorway) }
    }

    fun setDatePosition(position: DatePosition) {
        viewModelScope.launchPersisting { settingsRepository.setDatePosition(position) }
    }

    fun setDigitSize(size: DigitSize) {
        viewModelScope.launchPersisting { settingsRepository.setDigitSize(size) }
    }

    fun setFlipSoundEnabled(enabled: Boolean) {
        viewModelScope.launchPersisting { settingsRepository.setFlipSoundEnabled(enabled) }
    }

    fun setFlipSoundLevel(level: FlipSoundLevel) {
        viewModelScope.launchPersisting { settingsRepository.setFlipSoundLevel(level) }
    }

    fun setFrontCameraEnabled(enabled: Boolean) {
        viewModelScope.launchPersisting { settingsRepository.setFrontCameraEnabled(enabled) }
    }

    fun setPresenceAutoDim(enabled: Boolean) {
        viewModelScope.launchPersisting { settingsRepository.setPresenceAutoDim(enabled) }
    }

    fun setPresenceTimeout(timeout: PresenceTimeout) {
        viewModelScope.launchPersisting { settingsRepository.setPresenceTimeout(timeout) }
    }

    fun setWeatherEnabled(enabled: Boolean) {
        weatherController.setEnabled(enabled)
        if (enabled) {
            viewModelScope.launchPersisting { deskRepository.ensureWidgetEnabled(DeskWidgetId.Weather) }
        }
    }

    fun setAiBalanceEnabled(enabled: Boolean) {
        aiBalanceController.setEnabled(enabled)
        if (enabled) {
            viewModelScope.launchPersisting { deskRepository.ensureWidgetEnabled(DeskWidgetId.AiBalance) }
        }
    }

    fun saveAiBalanceConnection(baseUrl: String, password: String, quota: Long?) {
        aiBalanceController.saveAndRefresh(baseUrl, password, quota)
        viewModelScope.launchPersisting { deskRepository.ensureWidgetEnabled(DeskWidgetId.AiBalance) }
    }

    fun refreshAiBalance() = aiBalanceController.refreshIfNeeded(force = true)

    fun clearAiBalance() = aiBalanceController.clear()

    fun setUseLocation(enabled: Boolean) = weatherController.setUseLocation(enabled)

    fun onLocationDenied() = weatherController.onLocationDenied()

    fun useCurrentLocation(hereLabel: String) = weatherController.useCurrentLocation(hereLabel)

    fun setCaiyunToken(raw: String) = weatherController.setCaiyunToken(raw)

    fun searchCity(raw: String) = weatherController.searchCity(raw)

    fun selectCity(city: CityCandidate) = weatherController.selectCity(city)

    private fun leaveBlockingPage() {
        destinationState.value = AppDestination.Clock
        burnInController.setPagePaused(false)
    }

    private companion object {
        const val INTRO_HINT_MILLIS: Long = 7_000L
    }
}
