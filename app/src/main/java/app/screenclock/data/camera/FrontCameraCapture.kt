package app.screenclock.data.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import android.util.Size
import android.view.Surface
import androidx.annotation.MainThread
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import java.util.concurrent.Executors

internal enum class FrontCameraStatus { Off, PermissionRequired, NoFrontCamera, Starting, Streaming, Unavailable }

internal fun Context.hasCameraPermission(): Boolean =
    checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

internal fun Context.hasFrontCamera(): Boolean =
    packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT)

internal fun canCaptureFrontCamera(enabled: Boolean, resumed: Boolean, permission: Boolean): Boolean =
    enabled && resumed && permission

private const val TAG = "ScreenClockCamera"
private const val MAX_PIXELS = 1280 * 720
private val frameExecutor by lazy { Executors.newSingleThreadExecutor() }

/** One foreground-only CameraX binding, with no Preview, VideoCapture, or background service. */
@MainThread
internal class FrontCameraCapture(
    private val context: Context,
    private val owner: LifecycleOwner,
    private val consumer: FrontCameraFrameConsumer,
    private val onStatus: (FrontCameraStatus) -> Unit,
) : AutoCloseable {
    private val main = ContextCompat.getMainExecutor(context)
    @Volatile private var closed = false
    private var provider: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null
    private var cameraInfo: CameraInfo? = null
    private var rotation = Surface.ROTATION_0
    private var hasFrame = false // main thread
    private val observer = Observer<CameraState> { reportState(it) }

    private fun reportState(state: CameraState) {
        if (closed) return
        if (state.type != CameraState.Type.OPEN || state.error != null) hasFrame = false
        onStatus(
            when {
                state.error != null -> FrontCameraStatus.Unavailable
                hasFrame -> FrontCameraStatus.Streaming
                else -> FrontCameraStatus.Starting
            },
        )
    }

    @SuppressLint("MissingPermission") // Checked here and again after asynchronous initialization.
    fun start() {
        if (!context.hasCameraPermission()) {
            onStatus(FrontCameraStatus.PermissionRequired)
            return
        }
        onStatus(FrontCameraStatus.Starting)
        val pending = ProcessCameraProvider.getInstance(context)
        pending.addListener({
            val resumed = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            val permission = context.hasCameraPermission()
            if (!canCaptureFrontCamera(enabled = !closed, resumed = resumed, permission = permission)) {
                if (!closed && resumed && !permission) onStatus(FrontCameraStatus.PermissionRequired)
                return@addListener
            }
            try {
                val ready = pending.get()
                val selector = CameraSelector.DEFAULT_FRONT_CAMERA
                if (!ready.hasCamera(selector)) {
                    onStatus(FrontCameraStatus.NoFrontCamera)
                    return@addListener
                }
                val frames = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setTargetRotation(rotation)
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setResolutionStrategy(
                                ResolutionStrategy(Size(320, 240), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER),
                            )
                            .setResolutionFilter { sizes, _ -> sizes.filter { it.width * it.height <= MAX_PIXELS } }
                            .build(),
                    )
                    .build()
                provider = ready
                analysis = frames
                var lastSample: Long? = null // analysis thread
                frames.setAnalyzer(frameExecutor) { image ->
                    val frame = try {
                        image.use {
                            if (closed) return@setAnalyzer
                            val now = SystemClock.elapsedRealtimeNanos()
                            if (!shouldSampleFrontFrame(lastSample, now)) return@setAnalyzer
                            lastSample = now
                            val plane = image.planes[0]
                            FrontCameraFrame(
                                image.width, image.height, image.imageInfo.rotationDegrees, image.imageInfo.timestamp,
                                copyLuma(plane.buffer, image.width, image.height, plane.rowStride, plane.pixelStride),
                            )
                        }
                    } catch (error: RuntimeException) {
                        Log.w(TAG, "Could not read front camera frame", error)
                        return@setAnalyzer
                    }
                    if (!closed) {
                        main.execute {
                            val state = cameraInfo?.cameraState?.value
                            if (!closed && !hasFrame && state?.type == CameraState.Type.OPEN && state.error == null) {
                                hasFrame = true
                                reportState(state)
                            }
                        }
                        consumer.onFrame(frame)
                    }
                }
                cameraInfo = ready.bindToLifecycle(owner, selector, frames).cameraInfo.also {
                    it.cameraState.observeForever(observer)
                }
            } catch (error: Exception) {
                Log.w(TAG, "Unable to bind front camera", error)
                close()
                onStatus(if (context.hasCameraPermission()) FrontCameraStatus.Unavailable else FrontCameraStatus.PermissionRequired)
            }
        }, main)
    }

    fun updateRotation(value: Int) {
        rotation = value
        analysis?.targetRotation = value
    }

    override fun close() {
        if (closed) return
        closed = true
        cameraInfo?.cameraState?.removeObserver(observer)
        analysis?.let {
            it.clearAnalyzer()
            provider?.unbind(it)
        }
        cameraInfo = null
        analysis = null
        provider = null
    }
}
