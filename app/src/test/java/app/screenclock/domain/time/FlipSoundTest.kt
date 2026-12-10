package app.screenclock.domain.time

import java.time.LocalDateTime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlipSoundTest {
    @Test
    fun onlyTheNextMinuteMakesASound() {
        val minute = LocalDateTime.of(2026, 12, 9, 23, 59)
        assertTrue(shouldPlayFlip(minute, minute.plusMinutes(1)))
        assertFalse(shouldPlayFlip(null, minute))
        assertFalse(shouldPlayFlip(minute, minute))
        assertFalse(shouldPlayFlip(minute, minute.plusMinutes(2)))
        assertFalse(shouldPlayFlip(minute, minute.minusMinutes(1)))
    }
}
