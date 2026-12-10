package app.screenclock.domain.time

import java.time.LocalDateTime

enum class FlipSoundLevel(val gain: Float) {
    Low(0.28f),
    Medium(0.55f),
    High(1f),
    ;

    companion object {
        fun fromStored(value: String?): FlipSoundLevel = entries.firstOrNull { it.name == value } ?: Medium
    }
}

/** No click on initial display, system clock jumps, or backfilled minutes. */
internal fun shouldPlayFlip(previous: LocalDateTime?, shown: LocalDateTime): Boolean =
    previous?.plusMinutes(1) == shown
