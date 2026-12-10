package app.screenclock.data.camera

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.screenclock.ui.clock.frontCameraStatus
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FrontCameraInstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun optedInClockGetsOwnedFramesAndStopsOnPauseAndDisable() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        // Never silently request permission from a device running general UI tests.
        assumeTrue("Requires a front lens and camera permission granted before running tests",
            context.hasFrontCamera() && context.hasCameraPermission())
        val enabled = mutableStateOf(true)
        val count = AtomicInteger()
        val frame = AtomicReference<FrontCameraFrame>()
        val status = AtomicReference<FrontCameraStatus>()
        val consumer = FrontCameraFrameConsumer { sample ->
            frame.set(sample)
            count.incrementAndGet()
        }
        compose.setContent {
            val current = frontCameraStatus(enabled.value, consumer)
            SideEffect { status.set(current) }
            Text(current.name)
        }
        compose.waitUntil(timeoutMillis = 25_000) { count.get() >= 2 && status.get() == FrontCameraStatus.Streaming }
        val sample = frame.get()
        assertEquals(sample.width * sample.height, sample.luma.size)
        assertTrue(sample.luma.isNotEmpty())
        assertTrue(sample.rotationDegrees in listOf(0, 90, 180, 270))
        assertTrue(sample.timestampNanos > 0)

        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        assertFramesStop(count)
        val pausedCount = count.get()
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitUntil(timeoutMillis = 15_000) { count.get() > pausedCount && status.get() == FrontCameraStatus.Streaming }
        compose.runOnIdle { enabled.value = false }
        compose.waitUntil(timeoutMillis = 5_000) { status.get() == FrontCameraStatus.Off }
        assertFramesStop(count)
    }

    private fun assertFramesStop(count: AtomicInteger) {
        val stopped = count.get()
        // An active stream would deliver another frame within the bounded interval.
        assertThrows(ComposeTimeoutException::class.java) {
            compose.waitUntil(timeoutMillis = 1_100) { count.get() > stopped }
        }
        assertEquals(stopped, count.get())
    }
}
