package app.screenclock.ui.clock

import android.media.AudioAttributes
import android.media.SoundPool
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.screenclock.R
import app.screenclock.domain.time.FlipSoundLevel
import app.screenclock.domain.time.shouldPlayFlip
import java.time.LocalDateTime
import kotlinx.coroutines.flow.StateFlow

/** One short click per real minute transition, regardless of how many cards flip. */
@Composable
internal fun FlipSoundEffect(minutes: StateFlow<LocalDateTime>, level: FlipSoundLevel) {
    val context = LocalContext.current.applicationContext
    val owner = LocalLifecycleOwner.current
    val gain = rememberUpdatedState(level.gain)
    LaunchedEffect(context, owner, minutes) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val pool = SoundPool.Builder()
                .setMaxStreams(1)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .build()
            try {
                var loaded = false
                pool.setOnLoadCompleteListener { _, _, status -> loaded = status == 0 }
                val sound = pool.load(context, R.raw.flip_click, 1)
                var previous = minutes.value
                minutes.collect { shown ->
                    if (loaded && shouldPlayFlip(previous, shown)) {
                        val volume = gain.value
                        pool.play(sound, volume, volume, 1, 0, 1f)
                    }
                    previous = shown
                }
            } finally {
                pool.release()
            }
        }
    }
}
