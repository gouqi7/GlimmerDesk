package app.screenclock.data.desk

import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import app.screenclock.domain.desk.DeskBackgroundId
import app.screenclock.domain.desk.DeskConfig
import app.screenclock.domain.desk.DeskPosition
import app.screenclock.domain.desk.DeskUserLayout
import app.screenclock.domain.desk.DeskWidgetId
import app.screenclock.domain.desk.DeskWidgetLayout
import app.screenclock.domain.desk.WeatherWidgetStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class DeskRepositoryTest {
    private val versionKey = intPreferencesKey("desk_version")
    private val backgroundKey = stringPreferencesKey("desk_background")
    private val widgetsKey = stringPreferencesKey("desk_widgets")
    private val themeKey = stringPreferencesKey("theme")
    private val legacyPortraitX = floatPreferencesKey("portrait_clock_x")
    private val legacyPortraitY = floatPreferencesKey("portrait_clock_y")
    private val legacyLandscapeX = floatPreferencesKey("portrait_clock_landscape_x")
    private val legacyLandscapeY = floatPreferencesKey("portrait_clock_landscape_y")
    private val clockPortraitX = floatPreferencesKey("desk_clock_portrait_x")
    private val clockPortraitY = floatPreferencesKey("desk_clock_portrait_y")
    private val clockPortraitS = floatPreferencesKey("desk_clock_portrait_s")
    private val clockLandscapeX = floatPreferencesKey("desk_clock_landscape_x")
    private val weatherPortraitX = floatPreferencesKey("desk_weather_portrait_x")
    private val petPortraitX = floatPreferencesKey("desk_pet_portrait_x")
    private val voiceLandscapeY = floatPreferencesKey("desk_voice_landscape_y")
    private val voiceLandscapeS = floatPreferencesKey("desk_voice_landscape_s")

    @Test
    fun emptyPreferencesGiveTheDefaultDynamicDeskWithClockAndWeather() {
        val desk = mutablePreferencesOf().toDeskConfig()
        assertEquals(DeskConfig(), desk)
        assertEquals(DeskBackgroundId.Portrait, desk.background)
        assertEquals(listOf(DeskWidgetId.Clock, DeskWidgetId.Weather), desk.widgetOrder)
    }

    @Test
    fun legacyPortraitThemeBecomesTheBackgroundAndKeepsItsOffset() {
        val prefs = mutablePreferencesOf(
            themeKey to "Portrait",
            legacyPortraitX to 0.3f,
            legacyPortraitY to 0.8f,
            legacyLandscapeX to 0.7f,
            legacyLandscapeY to 0.2f,
        )
        val desk = prefs.toDeskConfig()
        assertEquals(DeskBackgroundId.Portrait, desk.background)
        assertEquals(DeskPosition.of(0.3f, 0.8f), desk.layoutOf(DeskWidgetId.Clock, landscape = false).position)
        assertEquals(DeskPosition.of(0.7f, 0.2f), desk.layoutOf(DeskWidgetId.Clock, landscape = true).position)
    }

    @Test
    fun storedLayoutRoundTripsScaleTransparencyActiveAndReservedSlots() {
        val prefs = mutablePreferencesOf()
        val desk = DeskConfig(
            background = DeskBackgroundId.OnlineWallpaper,
            widgetOrder = listOf(DeskWidgetId.Clock, DeskWidgetId.Weather, DeskWidgetId.Pet, DeskWidgetId.Voice),
            weatherStyle = WeatherWidgetStyle.Card,
            onlineWallpaperId = "nasa_aurora_iss",
            wallpaperFilePath = "/tmp/curated_nasa_aurora_iss.jpg",
            wallpaperIsVideo = false,
            wallpaperMotion = true,
            clockTransparentBackdrop = false,
            layout = DeskUserLayout(
                portrait = mapOf(
                    DeskWidgetId.Clock to DeskWidgetLayout(DeskPosition.of(0.2f, 0.4f), zIndex = 0, scale = 1.25f),
                    DeskWidgetId.Weather to DeskWidgetLayout(DeskPosition.of(0.6f, 0.9f), zIndex = 1, scale = 0.85f),
                    DeskWidgetId.Pet to DeskWidgetLayout(DeskPosition.of(0.15f, 0.65f), zIndex = 2, scale = 1.1f),
                    DeskWidgetId.Voice to DeskWidgetLayout(DeskPosition.of(0.82f, 0.88f), zIndex = 5, scale = 0.9f),
                ),
                landscape = mapOf(
                    DeskWidgetId.Clock to DeskWidgetLayout(DeskPosition.of(0.7f, 0.3f), zIndex = 1, scale = 0.95f),
                    DeskWidgetId.Weather to DeskWidgetLayout(DeskPosition.of(0.5f, 0.1f), zIndex = 0, scale = 1.15f),
                    DeskWidgetId.Pet to DeskWidgetLayout(DeskPosition.of(0.18f, 0.55f), zIndex = 2, scale = 1.0f),
                    DeskWidgetId.Voice to DeskWidgetLayout(DeskPosition.of(0.84f, 0.77f), zIndex = 5, scale = 1.3f),
                ),
            ),
        )
        prefs.writeDesk(desk)
        val restored = prefs.toDeskConfig()
        assertEquals(desk, restored)
        assertFalse(restored.clockTransparentBackdrop)
        assertEquals(4, prefs[versionKey])
        assertEquals(0.2f, prefs[clockPortraitX])
        assertEquals(1.25f, prefs[clockPortraitS])
        assertEquals(0.7f, prefs[clockLandscapeX])
        assertEquals(0.6f, prefs[weatherPortraitX])
        assertEquals(0.15f, prefs[petPortraitX])
        assertEquals(0.77f, prefs[voiceLandscapeY])
        assertEquals(1.3f, prefs[voiceLandscapeS])
    }

    @Test
    fun storedBackgroundWinsOverTheLegacyThemeOnceTheDeskExists() {
        val prefs = mutablePreferencesOf(
            themeKey to "Portrait",
            versionKey to 1,
            backgroundKey to "Ink",
            widgetsKey to "clock",
            clockPortraitX to 0.4f,
            clockPortraitY to 0.5f,
        )
        val desk = prefs.toDeskConfig()
        assertEquals(DeskBackgroundId.Ink, desk.background)
        assertEquals(DeskPosition.of(0.4f, 0.5f), desk.layoutOf(DeskWidgetId.Clock, landscape = false).position)
        assertEquals(1.0f, desk.layoutOf(DeskWidgetId.Clock, landscape = false).normalizedScale, 0.0001f)
    }

    @Test
    fun reservedKeysArePreservedWhileUnknownKeysAreDropped() {
        val prefs = mutablePreferencesOf(
            versionKey to 4,
            widgetsKey to "pet,weather,ai_balance,unknown",
        )
        assertEquals(
            listOf(DeskWidgetId.Pet, DeskWidgetId.Weather, DeskWidgetId.AiBalance),
            prefs.toDeskConfig().widgetOrder,
        )

        val blank = mutablePreferencesOf(versionKey to 4)
        assertEquals(listOf(DeskWidgetId.Clock, DeskWidgetId.Weather), blank.toDeskConfig().widgetOrder)
    }
}
