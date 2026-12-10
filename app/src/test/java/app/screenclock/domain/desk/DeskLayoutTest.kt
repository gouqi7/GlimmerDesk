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
    fun invalidStoredFractionsFallBackToCentre() {
        assertEquals(DeskPosition.of(0.5f, 0.5f), DeskPosition.of(null, null))
        assertEquals(DeskPosition.of(0.5f, 0.5f), DeskPosition.of(Float.NaN, Float.POSITIVE_INFINITY))
    }

    @Test
    fun movingOneOrientationLeavesTheOtherUntouched() {
        val moved = DeskPosition.of(0.3f, 0.7f)
        val desk = DeskConfig().withPosition(DeskWidgetId.Clock, landscape = true, position = moved)
        assertEquals(moved, desk.layoutOf(DeskWidgetId.Clock, landscape = true).position)
        assertEquals(
            DeskConfig.defaultLayout(DeskWidgetId.Clock, landscape = false).position,
            desk.layoutOf(DeskWidgetId.Clock, landscape = false).position,
        )
    }

    @Test
    fun movingAWidgetKeepsItsLayer() {
        val desk = DeskConfig(
            widgetOrder = listOf(DeskWidgetId.Clock, DeskWidgetId.Weather),
        ).withPosition(DeskWidgetId.Weather, landscape = false, position = DeskPosition.of(0.2f, 0.9f))
        assertEquals(1, desk.layoutOf(DeskWidgetId.Weather, landscape = false).zIndex)
        assertEquals(DeskPosition.of(0.2f, 0.9f), desk.layoutOf(DeskWidgetId.Weather, landscape = false).position)
    }

    @Test
    fun togglingAWidgetNeverDuplicatesIt() {
        val desk = DeskConfig()
            .withWidget(DeskWidgetId.Weather, enabled = true)
            .withWidget(DeskWidgetId.Weather, enabled = true)
            .withWidget(DeskWidgetId.Pet, enabled = true)
        assertEquals(listOf(DeskWidgetId.Clock, DeskWidgetId.Weather, DeskWidgetId.Pet), desk.widgetOrder)
        assertEquals(
            listOf(DeskWidgetId.Clock, DeskWidgetId.Pet),
            desk.withWidget(DeskWidgetId.Weather, enabled = false).widgetOrder,
        )
    }

    @Test
    fun draftStateRoundTripsDynamicBackgroundAndReservedSlots() {
        val desk = DeskConfig(
            background = DeskBackgroundId.Aurora,
            widgetOrder = listOf(DeskWidgetId.Clock, DeskWidgetId.Weather, DeskWidgetId.Pet, DeskWidgetId.Voice),
            weatherStyle = WeatherWidgetStyle.Card,
        )
            .withPosition(DeskWidgetId.Clock, landscape = true, position = DeskPosition.of(0.2f, 0.9f))
            .withPosition(DeskWidgetId.Voice, landscape = false, position = DeskPosition.of(0.85f, 0.88f))
        assertEquals(desk, deskConfigFromDraftState(desk.toDraftState()))
    }

    @Test
    fun brokenDraftStateFallsBackToNull() {
        assertEquals(null, deskConfigFromDraftState(listOf("Ink")))
        assertEquals(DeskConfig(), deskConfigFromDraftState(DeskConfig().toDraftState()))
    }

    @Test
    fun dynamicBackgroundsAndReservedCatalogAreWellDefined() {
        assertEquals(DeskBackgroundId.Portrait, DeskConfig().background)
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

    @Test
    fun draftStatePreservesOnlineWallpaperAndMotionChoice() {
        val desk = DeskConfig(
            background = DeskBackgroundId.OnlineWallpaper,
            onlineWallpaperId = "nasa_carina_nebula",
            wallpaperFilePath = "/data/user/0/app.glimmerdesk/files/wallpapers/curated_nasa_carina_nebula.jpg",
            wallpaperIsVideo = false,
            wallpaperMotion = false,
        )
        assertEquals(desk, deskConfigFromDraftState(desk.toDraftState()))
    }
}
