package app.screenclock.data.settings

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import app.screenclock.domain.presence.PresenceTimeout
import app.screenclock.domain.time.FlipSoundLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockHardwarePreferencesTest {
    @Test
    fun freshAndUpgradedInstallsDefaultSafely() {
        val prefs = emptyPreferences().toClockPreferences()
        assertFalse(prefs.flipSoundEnabled)
        assertFalse(prefs.frontCameraEnabled)
        assertEquals(FlipSoundLevel.Medium, prefs.flipSoundLevel)
        assertTrue(prefs.presenceAutoDim)
        assertEquals(PresenceTimeout.Min1, prefs.presenceTimeout)
    }

    @Test
    fun audioCameraAndPresenceOptInsDecodeIndependently() {
        val sound = booleanPreferencesKey("flip_sound_enabled")
        val camera = booleanPreferencesKey("front_camera_enabled")
        val volume = stringPreferencesKey("flip_sound_level")
        val autoDim = booleanPreferencesKey("presence_auto_dim")
        val timeout = stringPreferencesKey("presence_timeout")
        val audioOnly = preferencesOf(
            sound to true,
            camera to false,
            volume to "Low",
            autoDim to false,
            timeout to "Min5",
        ).toClockPreferences()
        val cameraOnly = preferencesOf(
            sound to false,
            camera to true,
            volume to "bad value",
            timeout to "invalid",
        ).toClockPreferences()
        assertTrue(audioOnly.flipSoundEnabled)
        assertFalse(audioOnly.frontCameraEnabled)
        assertEquals(FlipSoundLevel.Low, audioOnly.flipSoundLevel)
        assertFalse(audioOnly.presenceAutoDim)
        assertEquals(PresenceTimeout.Min5, audioOnly.presenceTimeout)

        assertFalse(cameraOnly.flipSoundEnabled)
        assertTrue(cameraOnly.frontCameraEnabled)
        assertEquals(FlipSoundLevel.Medium, cameraOnly.flipSoundLevel)
        assertTrue(cameraOnly.presenceAutoDim)
        assertEquals(PresenceTimeout.Min1, cameraOnly.presenceTimeout)
    }
}
