package app.screenclock.data.desk

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.screenclock.data.settings.clockSettingsStore
import app.screenclock.domain.desk.DeskBackgroundId
import app.screenclock.domain.desk.DeskConfig
import app.screenclock.domain.desk.DeskPosition
import app.screenclock.domain.desk.DeskUserLayout
import app.screenclock.domain.desk.DeskWidgetId
import app.screenclock.domain.desk.DeskWidgetLayout
import app.screenclock.domain.desk.WeatherWidgetStyle
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val DeskVersionKey = intPreferencesKey("desk_version")
private val DeskBackgroundKey = stringPreferencesKey("desk_background")
private val DeskWidgetsKey = stringPreferencesKey("desk_widgets")
private val DeskWeatherStyleKey = stringPreferencesKey("desk_weather_style")
private val DeskOnlineWallpaperIdKey = stringPreferencesKey("desk_online_wallpaper_id")
private val DeskWallpaperPathKey = stringPreferencesKey("desk_wallpaper_path")
private val DeskWallpaperIsVideoKey = booleanPreferencesKey("desk_wallpaper_is_video")
private val DeskWallpaperMotionKey = booleanPreferencesKey("desk_wallpaper_motion")

// Read-only migration keys preserved so any pre-desk install upgrades in place without losing coordinates.
private val LegacyThemeKey = stringPreferencesKey("theme")
private val LegacyPortraitX = floatPreferencesKey("portrait_clock_x")
private val LegacyPortraitY = floatPreferencesKey("portrait_clock_y")
private val LegacyLandscapeX = floatPreferencesKey("portrait_clock_landscape_x")
private val LegacyLandscapeY = floatPreferencesKey("portrait_clock_landscape_y")

private const val DESK_VERSION = 3

private fun xKey(id: DeskWidgetId, landscape: Boolean) =
    floatPreferencesKey("desk_${id.key}_${if (landscape) "landscape" else "portrait"}_x")

private fun yKey(id: DeskWidgetId, landscape: Boolean) =
    floatPreferencesKey("desk_${id.key}_${if (landscape) "landscape" else "portrait"}_y")

private fun zKey(id: DeskWidgetId, landscape: Boolean) =
    intPreferencesKey("desk_${id.key}_${if (landscape) "landscape" else "portrait"}_z")

/**
 * Persists the modular desk configuration inside the shared settings DataStore.
 * Key names (`desk_<widget>_<orientation>_<axis>`) stay stable across updates so
 * active widgets, wallpaper selections, and reserved slots survive every APK upgrade.
 */
class DeskRepository(private val context: Context) {
    val desk: Flow<DeskConfig> = context.clockSettingsStore.data
        .map { it.toDeskConfig() }
        .distinctUntilChanged()
        .catch { error ->
            if (error is IOException) emit(DeskConfig()) else throw error
        }

    suspend fun saveDesk(config: DeskConfig) {
        context.clockSettingsStore.edit { prefs -> prefs.writeDesk(config) }
    }
}

internal fun Preferences.toDeskConfig(): DeskConfig {
    val version = this[DeskVersionKey] ?: 0
    val legacyTheme = this[LegacyThemeKey]
    val background = when {
        this[DeskBackgroundKey] != null -> DeskBackgroundId.fromStored(this[DeskBackgroundKey])
        version == 0 && legacyTheme == "Portrait" -> DeskBackgroundId.Portrait
        else -> DeskBackgroundId.Portrait
    }
    val widgets = this[DeskWidgetsKey]
        ?.split(',')
        ?.mapNotNull(DeskWidgetId::fromKey)
        ?.distinct()
        ?: listOf(DeskWidgetId.Clock)
    val layout = if (version == 0) {
        val migrateLegacyPortrait = legacyTheme == "Portrait" &&
            (this[LegacyPortraitX] != null || this[LegacyPortraitY] != null ||
                this[LegacyLandscapeX] != null || this[LegacyLandscapeY] != null)
        if (migrateLegacyPortrait) {
            DeskUserLayout(
                portrait = mapOf(
                    DeskWidgetId.Clock to DeskWidgetLayout(
                        DeskPosition.of(this[LegacyPortraitX] ?: 0.5f, this[LegacyPortraitY] ?: 0.04f),
                    ),
                ),
                landscape = mapOf(
                    DeskWidgetId.Clock to DeskWidgetLayout(
                        DeskPosition.of(this[LegacyLandscapeX] ?: 0.5f, this[LegacyLandscapeY] ?: 0.04f),
                    ),
                ),
            )
        } else {
            DeskUserLayout(emptyMap(), emptyMap())
        }
    } else {
        DeskUserLayout(
            portrait = DeskWidgetId.entries.fold(emptyMap()) { acc, id ->
                acc + storedLayout(id, this[xKey(id, false)], this[yKey(id, false)], this[zKey(id, false)])
            },
            landscape = DeskWidgetId.entries.fold(emptyMap()) { acc, id ->
                acc + storedLayout(id, this[xKey(id, true)], this[yKey(id, true)], this[zKey(id, true)])
            },
        )
    }
    return DeskConfig(
        background = background,
        widgetOrder = widgets,
        weatherStyle = WeatherWidgetStyle.fromStored(this[DeskWeatherStyleKey]),
        layout = layout,
        onlineWallpaperId = this[DeskOnlineWallpaperIdKey]?.takeIf { it.isNotBlank() },
        wallpaperFilePath = this[DeskWallpaperPathKey]?.takeIf { it.isNotBlank() },
        wallpaperIsVideo = this[DeskWallpaperIsVideoKey] ?: false,
        wallpaperMotion = this[DeskWallpaperMotionKey] ?: true,
    )
}

/** A widget only enters the user layout once placed; otherwise curated defaults apply. */
private fun storedLayout(
    id: DeskWidgetId,
    x: Float?,
    y: Float?,
    zIndex: Int?,
): Map<DeskWidgetId, DeskWidgetLayout> {
    if (x == null && y == null) return emptyMap()
    return mapOf(id to DeskWidgetLayout(DeskPosition.of(x, y), zIndex ?: 0))
}

internal fun MutablePreferences.writeDesk(config: DeskConfig) {
    this[DeskVersionKey] = DESK_VERSION
    this[DeskBackgroundKey] = config.background.name
    this[DeskWidgetsKey] = config.widgetOrder.joinToString(",") { it.key }
    this[DeskWeatherStyleKey] = config.weatherStyle.name
    if (config.onlineWallpaperId.isNullOrBlank()) {
        remove(DeskOnlineWallpaperIdKey)
    } else {
        this[DeskOnlineWallpaperIdKey] = config.onlineWallpaperId
    }
    if (config.wallpaperFilePath.isNullOrBlank()) {
        remove(DeskWallpaperPathKey)
    } else {
        this[DeskWallpaperPathKey] = config.wallpaperFilePath
    }
    this[DeskWallpaperIsVideoKey] = config.wallpaperIsVideo
    this[DeskWallpaperMotionKey] = config.wallpaperMotion
    for (id in DeskWidgetId.entries) {
        val portrait = config.layout.portrait[id]
        val landscape = config.layout.landscape[id]
        if (portrait != null || id in config.widgetOrder) {
            val resolved = portrait ?: config.layoutOf(id, landscape = false)
            this[xKey(id, false)] = resolved.position.x
            this[yKey(id, false)] = resolved.position.y
            this[zKey(id, false)] = resolved.zIndex
        }
        if (landscape != null || id in config.widgetOrder) {
            val resolved = landscape ?: config.layoutOf(id, landscape = true)
            this[xKey(id, true)] = resolved.position.x
            this[yKey(id, true)] = resolved.position.y
            this[zKey(id, true)] = resolved.zIndex
        }
    }
}
