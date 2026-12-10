package app.screenclock.ui.theme.portrait

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import android.view.View
import androidx.annotation.RawRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import java.io.File

/**
 * Silent looping ambient video surface for built-in raw video scenes.
 * Falls back transparently to the static/gradient layer underneath if decoding fails.
 */
@Composable
internal fun LoopingBackdropVideo(
    @RawRes rawResId: Int,
    modifier: Modifier = Modifier,
) {
    val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (!state.isAtLeast(Lifecycle.State.STARTED)) return
    key(rawResId) {
        AndroidView(
            factory = { LoopingBackdropTexture(it, rawResId = rawResId, filePath = null) },
            modifier = modifier,
            onReset = null,
            onRelease = { it.close() },
        )
    }
}

/**
 * Silent looping ambient video surface for cached online or locally imported MP4 wallpapers.
 */
@Composable
internal fun LoopingFileBackdropVideo(
    filePath: String,
    modifier: Modifier = Modifier,
) {
    val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    if (!state.isAtLeast(Lifecycle.State.STARTED)) return
    if (!File(filePath).isFile) return
    key(filePath) {
        AndroidView(
            factory = { LoopingBackdropTexture(it, rawResId = null, filePath = filePath) },
            modifier = modifier,
            onReset = null,
            onRelease = { it.close() },
        )
    }
}

/** TextureView keeps this inset cleanly inside the Compose view hierarchy. */
private class LoopingBackdropTexture(
    context: Context,
    @RawRes private val rawResId: Int?,
    private val filePath: String?,
) : TextureView(context), TextureView.SurfaceTextureListener {
    private var player: MediaPlayer? = null
    private var surface: Surface? = null

    init {
        isOpaque = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        surfaceTextureListener = this
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        releasePlayback()
        runCatching {
            val output = Surface(texture).also { surface = it }
            val media = MediaPlayer().also { player = it }
            when {
                rawResId != null -> resources.openRawResourceFd(rawResId).use { file ->
                    media.setDataSource(file.fileDescriptor, file.startOffset, file.length)
                }
                filePath != null -> media.setDataSource(filePath)
                else -> throw IllegalStateException("No video source")
            }
            media.setSurface(output)
            media.setVolume(0f, 0f)
            media.isLooping = true
            media.setOnPreparedListener { prepared ->
                if (player === prepared) runCatching { prepared.start() }.onFailure { hideVideo() }
            }
            media.setOnErrorListener { failed, _, _ ->
                if (player === failed) hideVideo()
                true
            }
            media.prepareAsync()
        }.onFailure { hideVideo() }
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        releasePlayback()
        return true
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit

    fun close() {
        surfaceTextureListener = null
        releasePlayback()
    }

    private fun hideVideo() {
        visibility = View.INVISIBLE
        releasePlayback()
    }

    private fun releasePlayback() {
        val active = player
        player = null
        active?.release()
        surface?.release()
        surface = null
    }
}
