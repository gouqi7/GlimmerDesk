package app.screenclock.ui.clock

import android.os.SystemClock
import android.view.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.screenclock.data.camera.FrontCameraCapture
import app.screenclock.data.camera.FrontCameraFrameConsumer
import app.screenclock.data.camera.FrontCameraStatus
import app.screenclock.data.camera.hasCameraPermission
import app.screenclock.data.camera.hasFrontCamera
import app.screenclock.domain.presence.PresenceConfig
import app.screenclock.domain.presence.PresenceDetector
import app.screenclock.domain.presence.PresenceSnapshot
import app.screenclock.domain.presence.PresenceTimeout

/**
 * Runs local front-camera presence sensing while the desk is resumed.
 * Resets the spatial baseline when screen rotation changes so flipped camera geometry never causes false locks.
 */
@Composable
internal fun frontCameraPresenceEffect(
    enabled: Boolean,
    timeout: PresenceTimeout,
    wakeGeneration: Int,
    onSnapshot: (PresenceSnapshot) -> Unit,
): FrontCameraStatus {
    val latestCallback by rememberUpdatedState(onSnapshot)
    LaunchedEffect(enabled) {
        if (!enabled) latestCallback(PresenceSnapshot())
    }
    if (!enabled) return FrontCameraStatus.Off
    return activeFrontCameraPresence(timeout, wakeGeneration, latestCallback)
}

@Composable
private fun activeFrontCameraPresence(
    timeout: PresenceTimeout,
    wakeGeneration: Int,
    onSnapshot: (PresenceSnapshot) -> Unit,
): FrontCameraStatus {
    val owner = LocalLifecycleOwner.current
    val view = LocalView.current
    val context = view.context.applicationContext
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }
    val configuration = LocalConfiguration.current
    val rotation = remember(configuration, view) { view.display?.rotation ?: Surface.ROTATION_0 }
    var status by remember { mutableStateOf(FrontCameraStatus.Off) }
    var capture by remember { mutableStateOf<FrontCameraCapture?>(null) }

    val detectorLock = remember { Any() }
    val detector = remember { PresenceDetector(PresenceConfig(absentTimeoutMillis = timeout.millis)) }
    val initialWakeGen = remember { mutableIntStateOf(wakeGeneration) }

    SideEffect {
        synchronized(detectorLock) {
            detector.updateConfig(PresenceConfig(absentTimeoutMillis = timeout.millis))
        }
    }

    // Recalibrate spatial 16x12 baseline whenever the device rotates.
    LaunchedEffect(rotation) {
        synchronized(detectorLock) {
            detector.reset()
        }
    }

    // Only react to NEW user taps while this effect is mounted, avoiding stale wake counts from other pages.
    LaunchedEffect(wakeGeneration) {
        if (wakeGeneration != initialWakeGen.intValue) {
            initialWakeGen.intValue = wakeGeneration
            val snapshot = synchronized(detectorLock) {
                detector.onUserInteraction(SystemClock.elapsedRealtime())
            }
            onSnapshot(snapshot)
        }
    }

    val consumer = remember(mainExecutor) {
        FrontCameraFrameConsumer { frame ->
            val snapshot = synchronized(detectorLock) {
                detector.process(
                    luma = frame.luma,
                    width = frame.width,
                    height = frame.height,
                    nowMillis = SystemClock.elapsedRealtime(),
                )
            }
            mainExecutor.execute { onSnapshot(snapshot) }
        }
    }

    LifecycleResumeEffect(context, owner, consumer) {
        synchronized(detectorLock) { detector.reset() }
        val session = when {
            !context.hasFrontCamera() -> {
                status = FrontCameraStatus.NoFrontCamera
                onSnapshot(PresenceSnapshot())
                null
            }
            !context.hasCameraPermission() -> {
                status = FrontCameraStatus.PermissionRequired
                onSnapshot(PresenceSnapshot())
                null
            }
            else -> FrontCameraCapture(context, owner, consumer) { status = it }.apply {
                updateRotation(rotation)
                start()
            }
        }
        capture = session
        onPauseOrDispose {
            session?.close()
            capture = null
            status = FrontCameraStatus.Off
            synchronized(detectorLock) { detector.reset() }
            onSnapshot(PresenceSnapshot())
        }
    }
    SideEffect { capture?.updateRotation(rotation) }
    return status
}
