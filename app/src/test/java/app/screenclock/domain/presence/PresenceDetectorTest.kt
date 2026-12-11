package app.screenclock.domain.presence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PresenceDetectorTest {
    /** Builds a synthetic grayscale frame with base luma and an optional centered foreground block. */
    private fun frame(
        width: Int = 64,
        height: Int = 48,
        baseLuma: Int = 100,
        subjectLuma: Int? = null,
        subjectShiftX: Int = 0,
    ): ByteArray {
        val data = ByteArray(width * height) { baseLuma.coerceIn(0, 255).toByte() }
        if (subjectLuma != null) {
            val xStart = (width / 4 + subjectShiftX).coerceIn(0, width - 1)
            val xEnd = (width * 3 / 4 + subjectShiftX).coerceIn(xStart + 1, width)
            val yStart = height / 4
            val yEnd = height * 3 / 4
            val v = subjectLuma.coerceIn(0, 255).toByte()
            for (y in yStart until yEnd) {
                for (x in xStart until xEnd) {
                    data[y * width + x] = v
                }
            }
        }
        return data
    }

    @Test
    fun extractsNormalizedGridAndRejectsInvalidBuffers() {
        val grid = extractLumaGrid(frame(baseLuma = 120), 64, 48)
        assertNotNull(grid)
        assertEquals(PRESENCE_GRID_SIZE, grid!!.cells.size)
        assertEquals(120f, grid.meanLuma, 0.01f)
        assertEquals(0f, grid.stdLuma, 0.01f)
        assertEquals(null, extractLumaGrid(ByteArray(10), 64, 48))
    }

    @Test
    fun calibratesEmptySceneThenDetectsPersonAndHoldsWhileSittingStill() {
        val detector = PresenceDetector(PresenceConfig(absentTimeoutMillis = 60_000L))
        val empty = frame(baseLuma = 100)
        // Calibration takes 3 frames (~1.5s at 2 fps).
        assertEquals(PresenceState.Calibrating, detector.process(empty, 64, 48, 0L).state)
        assertEquals(PresenceState.Calibrating, detector.process(empty, 64, 48, 500L).state)
        assertEquals(PresenceState.Absent, detector.process(empty, 64, 48, 1_000L).state)

        // Person enters the frame: requires 2 confirming frames to avoid single-frame glitches.
        val seated = frame(baseLuma = 100, subjectLuma = 165)
        assertEquals(PresenceState.Absent, detector.process(seated, 64, 48, 1_500L).state)
        val entered = detector.process(seated, 64, 48, 2_000L)
        assertEquals(PresenceState.Present, entered.state)
        assertTrue(entered.occupancyScore >= 0.34f)

        // Person sits completely still for 90s (longer than 60s absent timeout): frozen baseline keeps Present!
        val stillSeated = detector.process(seated, 64, 48, 92_000L)
        assertEquals(PresenceState.Present, stillSeated.state)

        // Person leaves at 120s (departure motion refreshes activity); stays Present during 60s grace period then enters Absent.
        assertEquals(PresenceState.Present, detector.process(empty, 64, 48, 120_000L).state)
        assertEquals(PresenceState.Present, detector.process(empty, 64, 48, 160_000L).state)
        assertEquals(PresenceState.Absent, detector.process(empty, 64, 48, 185_000L).state)
    }

    @Test
    fun globalAmbientLightShiftDoesNotCauseFalsePresence() {
        val detector = PresenceDetector(PresenceConfig(absentTimeoutMillis = 60_000L))
        // Calibrate on empty room with brightness 90.
        repeat(3) { i -> detector.process(frame(baseLuma = 90), 64, 48, i * 500L) }
        // Room sunlight brightens uniformly from 90 -> 150: zero-mean normalization ignores it.
        repeat(5) { i ->
            val snap = detector.process(frame(baseLuma = 150), 64, 48, 2_000L + i * 500L)
            assertEquals(PresenceState.Absent, snap.state)
        }
    }

    @Test
    fun darkOrOccludedCameraPausesInLowLightWithoutFalseTrigger() {
        val detector = PresenceDetector()
        val dark = frame(baseLuma = 4)
        val snap = detector.process(dark, 64, 48, 1_000L)
        assertEquals(PresenceState.LowLight, snap.state)
        assertFalse(presenceDimActive(sensingEnabled = true, autoDimEnabled = true, state = snap.state))
    }

    @Test
    fun userInteractionWakesFromAbsentImmediately() {
        val detector = PresenceDetector(PresenceConfig(absentTimeoutMillis = 30_000L))
        val empty = frame(baseLuma = 100)
        repeat(3) { i -> detector.process(empty, 64, 48, i * 500L) }
        assertEquals(PresenceState.Absent, detector.process(empty, 64, 48, 2_000L).state)

        val woken = detector.onUserInteraction(nowMillis = 5_000L)
        assertEquals(PresenceState.Present, woken.state)
        // Stays awake until absent timeout elapses.
        assertEquals(PresenceState.Present, detector.process(empty, 64, 48, 20_000L).state)
        assertEquals(PresenceState.Absent, detector.process(empty, 64, 48, 36_000L).state)
    }

    @Test
    fun userInteractionDuringInitialCalibrationIsNotOverwrittenByAbsent() {
        val detector = PresenceDetector(PresenceConfig(absentTimeoutMillis = 30_000L))
        val empty = frame(baseLuma = 100)
        assertEquals(PresenceState.Calibrating, detector.process(empty, 64, 48, 0L).state)
        assertEquals(PresenceState.Present, detector.onUserInteraction(nowMillis = 250L).state)
        // Calibration frames completing right after user tap must keep Present during timeout.
        assertEquals(PresenceState.Present, detector.process(empty, 64, 48, 500L).state)
        assertEquals(PresenceState.Present, detector.process(empty, 64, 48, 1_000L).state)
        assertEquals(PresenceState.Absent, detector.process(empty, 64, 48, 31_000L).state)
    }

    @Test
    fun staticCapPreventsPermanentLockFromMovedFurniture() {
        val detector = PresenceDetector(PresenceConfig(absentTimeoutMillis = 30_000L))
        val empty = frame(baseLuma = 100)
        repeat(3) { i -> detector.process(empty, 64, 48, i * 500L) }
        val chair = frame(baseLuma = 100, subjectLuma = 170)
        detector.process(chair, 64, 48, 2_000L)
        assertEquals(PresenceState.Present, detector.process(chair, 64, 48, 2_500L).state)

        // Past staticHoldCapMillis (180s) + absentTimeout (30s) with zero motion -> drops back to Absent.
        detector.process(chair, 64, 48, 185_000L)
        assertEquals(PresenceState.Absent, detector.process(chair, 64, 48, 220_000L).state)
    }

    @Test
    fun autoDimOnlyActivatesWhenEnabledAndAbsent() {
        assertTrue(presenceDimActive(sensingEnabled = true, autoDimEnabled = true, state = PresenceState.Absent))
        assertFalse(presenceDimActive(sensingEnabled = false, autoDimEnabled = true, state = PresenceState.Absent))
        assertFalse(presenceDimActive(sensingEnabled = true, autoDimEnabled = false, state = PresenceState.Absent))
        assertFalse(presenceDimActive(sensingEnabled = true, autoDimEnabled = true, state = PresenceState.Present))
        assertFalse(presenceDimActive(sensingEnabled = true, autoDimEnabled = true, state = PresenceState.Calibrating))
    }
}
