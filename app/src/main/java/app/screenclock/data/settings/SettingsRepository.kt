package app.screenclock.data.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.screenclock.domain.presence.PresenceTimeout
import app.screenclock.domain.time.ClockPreferences
import app.screenclock.domain.time.ClockThemeId
import app.screenclock.domain.time.ColorwayId
import app.screenclock.domain.time.DatePosition
import app.screenclock.domain.time.DigitSize
import app.screenclock.domain.time.FlipSoundLevel
import app.screenclock.domain.time.HourMode
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal val Context.clockSettingsStore by preferencesDataStore(name = "clock_settings")

private val HourModeKey = stringPreferencesKey("hour_mode")
private val ShowDateKey = booleanPreferencesKey("show_date")
private val ShowYearKey = booleanPreferencesKey("show_year")
private val ShowWeekdayKey = booleanPreferencesKey("show_weekday")
private val ShowLunarKey = booleanPreferencesKey("show_lunar_date")
private val ShowHolidayKey = booleanPreferencesKey("show_holiday")
private val ThemeKey = stringPreferencesKey("theme")
private val ColorwayKey = stringPreferencesKey("colorway")
private val DatePositionKey = stringPreferencesKey("date_position")
private val DigitSizeKey = stringPreferencesKey("digit_size")
private val FlipSoundKey = booleanPreferencesKey("flip_sound_enabled")
private val FlipSoundLevelKey = stringPreferencesKey("flip_sound_level")
private val FrontCameraKey = booleanPreferencesKey("front_camera_enabled")
private val PresenceAutoDimKey = booleanPreferencesKey("presence_auto_dim")
private val PresenceTimeoutKey = stringPreferencesKey("presence_timeout")

class SettingsRepository(private val context: Context) : SettingsStore {
    override val settings: Flow<ClockPreferences> = context.clockSettingsStore.data
        .map { prefs -> prefs.toClockPreferences() }
        .distinctUntilChanged()
        .catch { error ->
            if (error is IOException) emit(ClockPreferences()) else throw error
        }

    override suspend fun setHourMode(mode: HourMode) {
        context.clockSettingsStore.edit { prefs -> prefs[HourModeKey] = mode.name }
    }

    override suspend fun setShowDate(show: Boolean) {
        context.clockSettingsStore.edit { prefs -> prefs[ShowDateKey] = show }
    }

    override suspend fun setShowYear(show: Boolean) {
        context.clockSettingsStore.edit { prefs -> prefs[ShowYearKey] = show }
    }

    override suspend fun setShowWeekday(show: Boolean) {
        context.clockSettingsStore.edit { prefs -> prefs[ShowWeekdayKey] = show }
    }

    override suspend fun setShowLunarDate(show: Boolean) {
        context.clockSettingsStore.edit { prefs -> prefs[ShowLunarKey] = show }
    }

    override suspend fun setShowHoliday(show: Boolean) {
        context.clockSettingsStore.edit { prefs -> prefs[ShowHolidayKey] = show }
    }

    override suspend fun setTheme(theme: ClockThemeId) {
        context.clockSettingsStore.edit { prefs ->
            prefs[ThemeKey] = theme.name
            if (prefs[ColorwayKey] == null) {
                prefs[ColorwayKey] = ColorwayId.InkBlack.name
            }
        }
    }

    override suspend fun setColorway(colorway: ColorwayId) {
        context.clockSettingsStore.edit { prefs -> prefs[ColorwayKey] = colorway.name }
    }

    override suspend fun setDatePosition(position: DatePosition) {
        context.clockSettingsStore.edit { prefs -> prefs[DatePositionKey] = position.name }
    }

    override suspend fun setDigitSize(size: DigitSize) {
        context.clockSettingsStore.edit { prefs -> prefs[DigitSizeKey] = size.name }
    }

    override suspend fun setFlipSoundEnabled(enabled: Boolean) {
        context.clockSettingsStore.edit { it[FlipSoundKey] = enabled }
    }

    override suspend fun setFlipSoundLevel(level: FlipSoundLevel) {
        context.clockSettingsStore.edit { it[FlipSoundLevelKey] = level.name }
    }

    override suspend fun setFrontCameraEnabled(enabled: Boolean) {
        context.clockSettingsStore.edit { it[FrontCameraKey] = enabled }
    }

    override suspend fun setPresenceAutoDim(enabled: Boolean) {
        context.clockSettingsStore.edit { it[PresenceAutoDimKey] = enabled }
    }

    override suspend fun setPresenceTimeout(timeout: PresenceTimeout) {
        context.clockSettingsStore.edit { it[PresenceTimeoutKey] = timeout.name }
    }
}

internal fun Preferences.toClockPreferences(): ClockPreferences {
    return ClockPreferences(
        hourMode = HourMode.fromStored(this[HourModeKey]),
        showDate = this[ShowDateKey] ?: true,
        showYear = this[ShowYearKey] ?: true,
        showWeekday = this[ShowWeekdayKey] ?: true,
        showLunarDate = this[ShowLunarKey] ?: true,
        showHoliday = this[ShowHolidayKey] ?: true,
        theme = ClockThemeId.fromStored(this[ThemeKey]),
        colorway = ColorwayId.fromStored(this[ColorwayKey]),
        datePosition = DatePosition.fromStored(this[DatePositionKey]),
        digitSize = DigitSize.fromStored(this[DigitSizeKey]),
        flipSoundEnabled = this[FlipSoundKey] ?: false,
        flipSoundLevel = FlipSoundLevel.fromStored(this[FlipSoundLevelKey]),
        frontCameraEnabled = this[FrontCameraKey] ?: false,
        presenceAutoDim = this[PresenceAutoDimKey] ?: true,
        presenceTimeout = PresenceTimeout.fromStored(this[PresenceTimeoutKey]),
    )
}
