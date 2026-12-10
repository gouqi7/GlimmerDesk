package app.screenclock.domain.desk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeskLayoutTest {
    @Test
    fun dragMovesTheCentreAsAFractionAndStaysInside() {
        val start = DeskPosition.of(0.5f, 0.5f)
        assertEquals(DeskPosition.of(0.75f, 0.25f), start.movedBy(50f, -50f, 200f, 200f))
        assertEquals(DeskPosition.of(0f, 0f), DeskPosition.of(0.1f, 0.1f).movedBy(-500f, -500f, 100f, 100f))
        assertEquals(DeskPosition.of(1f, 1f), DeskPosition.of(0.9f, 0.9f).movedBy(500f, 500f, 100f, 100f))
        assertEquals(start, start.movedBy(100f, 100f, 0f, 0f))
    }

    @Test
    fun invalidStoredFractionsAndScalesFallBackSafely() {
        assertEquals(DeskPosition.of(0.5f, 0.5f), DeskPosition.of(null, null))
        assertEquals(DeskPosition.of(0.5f, 0.5f), DeskPosition.of(Float.NaN, Float.POSITIVE_INFINITY))
        assertEquals(DESK_SCALE_DEFAULT, normalizeDeskScale(null), 0.0001f)
        assertEquals(DESK_SCALE_DEFAULT, normalizeDeskScale(Float.NaN), 0.0001f)
        assertEquals(DESK_SCALE_MIN, normalizeDeskScale(0.1f), 0.0001f)
        assertEquals(DESK_SCALE_MAX, normalizeDeskScale(3.5f), 0.0001f)
    }

    @Test
    fun movingAndResizingOneOrientationLeavesTheOtherUntouched() {
        val moved = DeskPosition.of(0.3f, 0.7f)
        val desk = DeskConfig()
            .withPosition(DeskWidgetId.Clock, landscape = true, position = moved)
            .withScale(DeskWidgetId.Clock, landscape = true, scale = 1.3f)
        assertEquals(moved, desk.layoutOf(DeskWidgetId.Clock, landscape = true).position)
        assertEquals(1.3f, desk.layoutOf(DeskWidgetId.Clock, landscape = true).normalizedScale, 0.0001f)
        assertEquals(
            DeskConfig.defaultLayout(DeskWidgetId.Clock, landscape = false).position,
            desk.layoutOf(DeskWidgetId.Clock, landscape = false).position,
        )
        assertEquals(DESK_SCALE_DEFAULT, desk.layoutOf(DeskWidgetId.Clock, landscape = false).normalizedScale, 0.0001f)
    }

    @Test
    fun resetOrientationLayoutKeepsBackgroundAndOnlineWallpaperIntact() {
        val edited = DeskConfig(
            background = DeskBackgroundId.OnlineWallpaper,
            onlineWallpaperId = "nasa_carina_nebula",
            wallpaperFilePath = "/tmp/carina.jpg",
        )
            .withPosition(DeskWidgetId.Clock, landscape = false, position = DeskPosition.of(0.1f, 0.9f))
            .withScale(DeskWidgetId.Clock, landscape = false, scale = 1.4f)
            .withScale(DeskWidgetId.Clock, landscape = true, scale = 0.8f)

        val resetPortrait = edited.resetOrientationLayout(landscape = false)
        assertEquals(DeskBackgroundId.OnlineWallpaper, resetPortrait.background)
        assertEquals("nasa_carina_nebula", resetPortrait.onlineWallpaperId)
        assertEquals("/tmp/carina.jpg", resetPortrait.wallpaperFilePath)
        assertEquals(DESK_SCALE_DEFAULT, resetPortrait.layoutOf(DeskWidgetId.Clock, landscape = false).normalizedScale, 0.0001f)
        assertEquals(0.8f, resetPortrait.layoutOf(DeskWidgetId.Clock, landscape = true).normalizedScale, 0.0001f)
    }

    @Test
    fun clockCannotBeRemovedAndTogglingNeverDuplicates() {
        val desk = DeskConfig()
            .withWidget(DeskWidgetId.Clock, enabled = false)
            .withWidget(DeskWidgetId.Weather, enabled = true)
            .withWidget(DeskWidgetId.Pet, enabled = true)
        assertEquals(listOf(DeskWidgetId.Clock, DeskWidgetId.Weather, DeskWidgetId.Pet), desk.widgetOrder)
        assertEquals(
            listOf(DeskWidgetId.Clock, DeskWidgetId.Pet),
            desk.withWidget(DeskWidgetId.Weather, enabled = false).widgetOrder,
        )
    }

    @Test
    fun bringToFrontPlacesWidgetAboveAllOthers() {
        val desk = DeskConfig(widgetOrder = listOf(DeskWidgetId.Clock, DeskWidgetId.Weather, DeskWidgetId.Pet))
            .bringToFront(DeskWidgetId.Clock, landscape = false)
        assertTrue(
            desk.layoutOf(DeskWidgetId.Clock, landscape = false).zIndex >
                desk.layoutOf(DeskWidgetId.Pet, landscape = false).zIndex,
        )
    }

    @Test
    fun draftStateRoundTripsScaleTransparencyWallpaperAndReservedSlots() {
        val desk = DeskConfig(
            background = DeskBackgroundId.OnlineWallpaper,
            widgetOrder = listOf(DeskWidgetId.Clock, DeskWidgetId.Weather, DeskWidgetId.Pet, DeskWidgetId.Voice),
            weatherStyle = WeatherWidgetStyle.Card,
            onlineWallpaperId = "nasa_carina_nebula",
            wallpaperFilePath = "/data/user/0/app.glimmerdesk/files/wallpapers/curated_nasa_carina_nebula.jpg",
            wallpaperIsVideo = false,
            wallpaperMotion = false,
            clockTransparentBackdrop = false,
        )
            .withPosition(DeskWidgetId.Clock, landscape = true, position = DeskPosition.of(0.2f, 0.9f))
            .withScale(DeskWidgetId.Clock, landscape = true, scale = 1.25f)
            .withPosition(DeskWidgetId.Voice, landscape = false, position = DeskPosition.of(0.85f, 0.88f))
            .withScale(DeskWidgetId.Voice, landscape = false, scale = 0.75f)
        assertEquals(desk, deskConfigFromDraftState(desk.toDraftState()))
    }

    @Test
    fun brokenDraftStateFallsBackToNull() {
        assertEquals(null, deskConfigFromDraftState(listOf("Ink")))
        assertEquals(DeskConfig(), deskConfigFromDraftState(DeskConfig().toDraftState()))
    }

    @Test
    fun dynamicBackgroundsAndDefaultWeatherSlotAreWellDefined() {
        val defaultDesk = DeskConfig()
        assertEquals(DeskBackgroundId.Portrait, defaultDesk.background)
        assertTrue(defaultDesk.hasWidget(DeskWidgetId.Clock))
        assertTrue(defaultDesk.hasWidget(DeskWidgetId.Weather))
        assertTrue(defaultDesk.clockTransparentBackdrop)
        assertTrue(DeskBackgroundId.Portrait.isAnimated())
        assertTrue(DeskBackgroundId.Tunnel.isAnimated())
        assertTrue(DeskBackgroundId.Glitch.isAnimated())
        assertTrue(DeskBackgroundId.Aurora.isAnimated())
        assertTrue(DeskBackgroundId.Starfield.isAnimated())
        assertTrue(DeskBackgroundId.Waves.isAnimated())
        assertTrue(DeskBackgroundId.PixelRain.isAnimated())
        assertTrue(DeskBackgroundId.NebulaShader.isAnimated())
        assertTrue(DeskBackgroundId.OnlineWallpaper.isAnimated())
        assertTrue(DeskBackgroundId.CustomMedia.isAnimated())
        assertFalse(DeskBackgroundId.Ink.isAnimated())
        assertEquals(listOf(DeskWidgetId.Clock, DeskWidgetId.Weather), DeskWidgetId.activeWidgets)
        assertEquals(
            listOf(DeskWidgetId.Pet, DeskWidgetId.Music, DeskWidgetId.AiBalance, DeskWidgetId.Voice),
            DeskWidgetId.reservedWidgets,
        )
    }
}
