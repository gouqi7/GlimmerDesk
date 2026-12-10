package app.screenclock.data.camera

import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrontCameraFrameTest {
    @Test
    fun cameraRequiresAllThreeGates() {
        for (enabled in listOf(false, true)) {
            for (resumed in listOf(false, true)) {
                for (permission in listOf(false, true)) {
                    assertEquals(enabled && resumed && permission, canCaptureFrontCamera(enabled, resumed, permission))
                }
            }
        }
    }

    @Test
    fun skipsPaddingAndSupportsABufferThatEndsAtTheLastPixel() {
        val source = ByteBuffer.wrap(byteArrayOf(99, 1, 2, 99, 99, 3, 4)).apply { position(1) }
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), copyLuma(source, 2, 2, 4, 1))
        assertEquals(1, source.position())
    }

    @Test
    fun skipsInterleavedBytesWhenThePixelStrideIsLarger() {
        val source = ByteBuffer.wrap(byteArrayOf(1, 99, 2, 99, 3, 99, 4))
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), copyLuma(source, 2, 2, 4, 2))
    }

    @Test
    fun samplingIsLimitedToTwicePerSecond() {
        assertTrue(shouldSampleFrontFrame(null, 12L))
        assertFalse(shouldSampleFrontFrame(12L, 500_000_011L))
        assertTrue(shouldSampleFrontFrame(12L, 500_000_012L))
    }
}
