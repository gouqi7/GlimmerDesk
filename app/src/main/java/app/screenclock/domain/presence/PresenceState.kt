package app.screenclock.domain.presence

/**
 * Pure-Kotlin local presence sensing configuration and state model.
 * Uses downsampled grayscale luma grids from the front camera — no images are stored or uploaded.
 */
enum class PresenceState {
    /** Presence sensing is turned off. */
    Off,
    /** Building the initial empty-room background baseline (~1.5s). */
    Calibrating,
    /** Someone is detected in front of the desk. */
    Present,
    /** No motion or foreground occupancy for longer than the configured timeout. */
    Absent,
    /** Ambient light is too low or the lens is occluded; sensing pauses without false triggers. */
    LowLight,
}

/** How long the desk stays awake after the last detected activity before entering Absent. */
enum class PresenceTimeout(val seconds: Int) {
    Sec30(30),
    Min1(60),
    Min3(180),
    Min5(300),
    ;

    val millis: Long get() = seconds * 1_000L

    companion object {
        fun fromStored(value: String?): PresenceTimeout =
            entries.firstOrNull { it.name == value } ?: Min1
    }
}

/**
 * Observable snapshot shared by the desk shell, window dimmer, and future companions
 * (desk pet reactions, Xiaozhi voice wake awareness).
 */
data class PresenceSnapshot(
    val state: PresenceState = PresenceState.Off,
    val motionScore: Float = 0f,
    val occupancyScore: Float = 0f,
    val meanLuma: Float = 0f,
    val lastActiveAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
)

/**
 * Whether presence sensing should dim the window right now.
 * Only triggers when the feature is enabled, auto-dim is on, and the detector confirmed Absent.
 */
fun presenceDimActive(
    sensingEnabled: Boolean,
    autoDimEnabled: Boolean,
    state: PresenceState,
): Boolean = sensingEnabled && autoDimEnabled && state == PresenceState.Absent
