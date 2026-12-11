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
import app.screenclock.domain.desk.normalizeDeskScale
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
private val DeskClockTransparentKey = booleanPreferencesKey("desk_clock_transparent")

// Read-only migration keys preserved so any pre-desk install upgrades in place without losing coordinates.
private val LegacyThemeKey = stringPreferencesKey("theme")
private val LegacyPortraitX = floatPreferencesKey("portrait_clock_x")
private val LegacyPortraitY = floatPreferencesKey("portrait_clock_y")
private val LegacyLandscapeX = floatPreferencesKey("portrait_clock_landscape_x")
private val LegacyLandscapeY = floatPreferencesKey("portrait_clock_landscape_y")

private const val DESK_VERSION = 4

private fun xKey(id: DeskWidgetId, landscape: Boolean) =
    floatPreferencesKey("desk_${id.key}_${if (landscape) "landscape" else "portrait"}_x")

private fun yKey(id: DeskWidgetId, landscape: Boolean) =
    floatPreferencesKey("desk_${id.key}_${if (landscape) "landscape" else "portrait"}_y")

private fun zKey(id: DeskWidgetId, landscape: Boolean) =
    intPreferencesKey("desk_${id.key}_${if (landscape) "landscape" else "portrait"}_z")

private fun sKey(id: DeskWidgetId, landscape: Boolean) =
    floatPreferencesKey("desk_${id.key}_${if (landscape) "landscape" else "portrait"}_s")

/**
 * Persists the modular desk configuration inside the shared settings DataStore.
 * Key names (`desk_<widget>_<orientation>_<x|y|z|s>`) stay stable across updates so
 * positions, scales, wallpapers, and reserved slots survive every APK upgrade.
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

    /**
     * Atomically appends [id] to the persisted widget order inside a single DataStore transaction,
     * avoiding race conditions with concurrent settings writes or stale in-memory snapshots.
     */
    suspend fun ensureWidgetEnabled(id: DeskWidgetId) {
        context.clockSettingsStore.edit { prefs ->
            val current = prefs.toDeskConfig()
            if (!current.hasWidget(id)) {
                prefs.writeDesk(current.copy(widgetOrder = (current.widgetOrder + id).distinct()))
            }
        }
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
        ?: listOf(DeskWidgetId.Clock, DeskWidgetId.Weather)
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
                acc + storedLayout(
                    id,
                    this[xKey(id, false)],
                    this[yKey(id, false)],
                    this[zKey(id, false)],
                    this[sKey(id, false)],
                )
            },
            landscape = DeskWidgetId.entries.fold(emptyMap()) { acc, id ->
                acc + storedLayout(
                    id,
                    this[xKey(id, true)],
                    this[yKey(id, true)],
                    this[zKey(id, true)],
                    this[sKey(id, true)],
                )
            },
        )
    }
    return DeskConfig(
        background = background,
        widgetOrder = widgets.ifEmpty { listOf(DeskWidgetId.Clock) },
        weatherStyle = WeatherWidgetStyle.fromStored(this[DeskWeatherStyleKey]),
        layout = layout,
        onlineWallpaperId = this[DeskOnlineWallpaperIdKey]?.takeIf { it.isNotBlank() },
        wallpaperFilePath = this[DeskWallpaperPathKey]?.takeIf { it.isNotBlank() },
        wallpaperIsVideo = this[DeskWallpaperIsVideoKey] ?: false,
        wallpaperMotion = this[DeskWallpaperMotionKey] ?: true,
        clockTransparentBackdrop = this[DeskClockTransparentKey] ?: true,
    )
}

/** A widget enters the user layout if position or scale was explicitly saved. */
private fun storedLayout(
    id: DeskWidgetId,
    x: Float?,
    y: Float?,
    zIndex: Int?,
    scale: Float?,
): Map<DeskWidgetId, DeskWidgetLayout> {
    if (x == null && y == null && scale == null) return emptyMap()
    return mapOf(
        id to DeskWidgetLayout(
            position = DeskPosition.of(x, y),
            zIndex = zIndex ?: 0,
            scale = normalizeDeskScale(scale),
        ),
    )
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
    this[DeskClockTransparentKey] = config.clockTransparentBackdrop
    for (id in DeskWidgetId.entries) {
        val portrait = config.layout.portrait[id]
        val landscape = config.layout.landscape[id]
        if (portrait != null) {
            this[xKey(id, false)] = portrait.position.x
            this[yKey(id, false)] = portrait.position.y
            this[zKey(id, false)] = portrait.zIndex
            this[sKey(id, false)] = portrait.normalizedScale
        } else {
            remove(xKey(id, false))
            remove(yKey(id, false))
            remove(zKey(id, false))
            remove(sKey(id, false))
        }
        if (landscape != null) {
            this[xKey(id, true)] = landscape.position.x
            this[yKey(id, true)] = landscape.position.y
            this[zKey(id, true)] = landscape.zIndex
            this[sKey(id, true)] = landscape.normalizedScale
        } else {
            remove(xKey(id, true))
            remove(yKey(id, true))
            remove(zKey(id, true))
            remove(sKey(id, true))
        }
    }
}
