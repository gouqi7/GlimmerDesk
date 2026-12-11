package app.screenclock.domain.presence

import kotlin.math.abs
import kotlin.math.sqrt

internal const val PRESENCE_GRID_COLS = 16
internal const val PRESENCE_GRID_ROWS = 12
internal const val PRESENCE_GRID_SIZE = PRESENCE_GRID_COLS * PRESENCE_GRID_ROWS

/** Tunable thresholds for local grayscale presence detection. */
data class PresenceConfig(
    val absentTimeoutMillis: Long = PresenceTimeout.Min1.millis,
    val lowLightLumaThreshold: Float = 14f,
    val lowLightStdThreshold: Float = 8f,
    val cellMotionDiff: Float = 9f,
    val cellOccupancyDiff: Float = 13f,
    val motionEnterThreshold: Float = 0.22f,
    val motionKeepThreshold: Float = 0.15f,
    val occupancyEnterThreshold: Float = 0.34f,
    val occupancyKeepThreshold: Float = 0.24f,
    val enterConfirmFrames: Int = 2,
    val calibrationFrames: Int = 3,
    val backgroundAlpha: Float = 0.08f,
) {
    /** Prevent a permanently moved chair/object from locking Present forever. */
    val staticHoldCapMillis: Long
        get() = maxOf(absentTimeoutMillis * 3L, 180_000L)
}

/** Downsampled spatial summary extracted from one grayscale Y-plane frame. */
data class LumaGrid(
    val cells: FloatArray,
    val meanLuma: Float,
    val stdLuma: Float,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LumaGrid) return false
        return meanLuma == other.meanLuma && stdLuma == other.stdLuma && cells.contentEquals(other.cells)
    }

    override fun hashCode(): Int {
        var result = cells.contentHashCode()
        result = 31 * result + meanLuma.hashCode()
        result = 31 * result + stdLuma.hashCode()
        return result
    }
}

/**
 * Downsamples an arbitrary grayscale Y-plane into a fixed 16x12 average-luma grid.
 * Strips all facial detail, runs in <0.5ms on low-end devices, and works across all resolutions.
 */
fun extractLumaGrid(
    luma: ByteArray,
    width: Int,
    height: Int,
    cols: Int = PRESENCE_GRID_COLS,
    rows: Int = PRESENCE_GRID_ROWS,
): LumaGrid? {
    if (width <= 0 || height <= 0 || cols <= 0 || rows <= 0) return null
    if (luma.size < width * height) return null
    val cells = FloatArray(cols * rows)
    var globalSum = 0.0
    for (gy in 0 until rows) {
        val y0 = (gy * height) / rows
        val y1 = (((gy + 1) * height) / rows).coerceAtLeast(y0 + 1).coerceAtMost(height)
        for (gx in 0 until cols) {
            val x0 = (gx * width) / cols
            val x1 = (((gx + 1) * width) / cols).coerceAtLeast(x0 + 1).coerceAtMost(width)
            var sum = 0L
            var count = 0
            for (y in y0 until y1) {
                val rowOffset = y * width
                for (x in x0 until x1) {
                    sum += luma[rowOffset + x].toInt() and 0xFF
                    count++
                }
            }
            val cellMean = if (count > 0) sum.toFloat() / count else 0f
            cells[gy * cols + gx] = cellMean
            globalSum += cellMean
        }
    }
    val mean = (globalSum / cells.size).toFloat()
    var varianceSum = 0.0
    for (v in cells) {
        val d = v - mean
        varianceSum += d * d
    }
    val std = sqrt(varianceSum / cells.size).toFloat()
    return LumaGrid(cells = cells, meanLuma = mean, stdLuma = std)
}

/**
 * Stateful local presence detector using illumination-compensated dual-channel differencing:
 *  1. Short-term inter-frame motion catches walking up, sitting down, or waving.
 *  2. Frozen-baseline foreground occupancy keeps Present stable while a user sits still reading.
 *  3. Hysteresis confirmation + low-light guard prevent flicker and dark-noise false alarms.
 */
class PresenceDetector(
    private var config: PresenceConfig = PresenceConfig(),
) {
    private var state: PresenceState = PresenceState.Calibrating
    private var calibratedCount = 0
    private var confirmStreak = 0
    private var prevNorm: FloatArray? = null
    private var baselineNorm: FloatArray? = null
    private var lastMotionAtMillis: Long = 0L
    private var lastActiveAtMillis: Long = 0L
    private var hasUserActivity: Boolean = false

    fun updateConfig(newConfig: PresenceConfig) {
        config = newConfig
    }

    fun reset() {
        state = PresenceState.Calibrating
        calibratedCount = 0
        confirmStreak = 0
        prevNorm = null
        baselineNorm = null
        lastMotionAtMillis = 0L
        lastActiveAtMillis = 0L
        hasUserActivity = false
    }

    /**
     * External screen tap immediately wakes the desk without waiting for the next camera frame,
     * and survives ongoing initial calibration without snapping back to Absent prematurely.
     */
    fun onUserInteraction(nowMillis: Long): PresenceSnapshot {
        state = PresenceState.Present
        confirmStreak = config.enterConfirmFrames
        lastMotionAtMillis = nowMillis
        lastActiveAtMillis = nowMillis
        hasUserActivity = true
        return PresenceSnapshot(
            state = state,
            motionScore = 1f,
            occupancyScore = 1f,
            meanLuma = 0f,
            lastActiveAtMillis = lastActiveAtMillis,
            updatedAtMillis = nowMillis,
        )
    }

    fun process(luma: ByteArray, width: Int, height: Int, nowMillis: Long): PresenceSnapshot {
        val grid = extractLumaGrid(luma, width, height) ?: return snapshot(0f, 0f, 0f, nowMillis)
        return processGrid(grid, nowMillis)
    }

    fun processGrid(grid: LumaGrid, nowMillis: Long): PresenceSnapshot {
        // 1. Dark / occluded camera guard: pause without corrupting background model.
        if (grid.meanLuma < config.lowLightLumaThreshold && grid.stdLuma < config.lowLightStdThreshold) {
            state = PresenceState.LowLight
            confirmStreak = 0
            return snapshot(0f, 0f, grid.meanLuma, nowMillis)
        }

        // 2. Illumination compensation (zero-mean per frame cancels gradual ambient light shifts).
        val norm = FloatArray(grid.cells.size) { i -> grid.cells[i] - grid.meanLuma }

        // 3. Initial baseline calibration (~1.5s at 2 fps).
        if (calibratedCount < config.calibrationFrames || baselineNorm == null) {
            val base = baselineNorm
            if (base == null) {
                baselineNorm = norm.copyOf()
            } else {
                val blend = 1f / (calibratedCount + 1)
                for (i in base.indices) {
                    base[i] = base[i] * (1f - blend) + norm[i] * blend
                }
            }
            prevNorm = norm
            calibratedCount++
            val userStillActive = hasUserActivity && (nowMillis - lastActiveAtMillis) < config.absentTimeoutMillis
            state = when {
                userStillActive -> PresenceState.Present
                calibratedCount >= config.calibrationFrames -> PresenceState.Absent
                else -> PresenceState.Calibrating
            }
            return snapshot(0f, 0f, grid.meanLuma, nowMillis)
        }

        // 4. Dual-channel feature extraction.
        val previous = prevNorm ?: norm
        val baseline = baselineNorm!!
        val motionScore = computeScore(norm, previous, config.cellMotionDiff, madScale = 18f, ratioScale = 0.18f, madWeight = 0.6f)
        val occupancyScore = computeScore(norm, baseline, config.cellOccupancyDiff, madScale = 20f, ratioScale = 0.22f, madWeight = 0.35f)
        prevNorm = norm

        // 5. Hysteresis state transitions.
        val strongTrigger = motionScore >= config.motionEnterThreshold || occupancyScore >= config.occupancyEnterThreshold
        when (state) {
            PresenceState.Present -> {
                if (motionScore >= config.motionKeepThreshold) {
                    lastMotionAtMillis = nowMillis
                    lastActiveAtMillis = nowMillis
                    hasUserActivity = true
                } else {
                    val withinStaticCap = (nowMillis - lastMotionAtMillis) < config.staticHoldCapMillis
                    if (occupancyScore >= config.occupancyKeepThreshold && withinStaticCap) {
                        lastActiveAtMillis = nowMillis
                    }
                }
                if (nowMillis - lastActiveAtMillis >= config.absentTimeoutMillis) {
                    state = PresenceState.Absent
                    confirmStreak = 0
                    hasUserActivity = false
                    adaptBaseline(baseline, norm, alpha = config.backgroundAlpha * 2f)
                }
            }
            PresenceState.Absent, PresenceState.LowLight, PresenceState.Calibrating, PresenceState.Off -> {
                if (strongTrigger) {
                    confirmStreak++
                    if (confirmStreak >= config.enterConfirmFrames) {
                        state = PresenceState.Present
                        lastMotionAtMillis = nowMillis
                        lastActiveAtMillis = nowMillis
                        hasUserActivity = true
                    }
                } else {
                    confirmStreak = 0
                    state = PresenceState.Absent
                    adaptBaseline(baseline, norm, alpha = config.backgroundAlpha)
                }
            }
        }
        return snapshot(motionScore, occupancyScore, grid.meanLuma, nowMillis)
    }

    private fun computeScore(
        current: FloatArray,
        reference: FloatArray,
        cellDiffThreshold: Float,
        madScale: Float,
        ratioScale: Float,
        madWeight: Float,
    ): Float {
        var absSum = 0f
        var activeCount = 0
        for (i in current.indices) {
            val diff = abs(current[i] - reference[i])
            absSum += diff
            if (diff >= cellDiffThreshold) activeCount++
        }
        val mad = absSum / current.size
        val activeRatio = activeCount.toFloat() / current.size
        val madTerm = (mad / madScale).coerceIn(0f, 1f)
        val ratioTerm = (activeRatio / ratioScale).coerceIn(0f, 1f)
        return (madTerm * madWeight + ratioTerm * (1f - madWeight)).coerceIn(0f, 1f)
    }

    private fun adaptBaseline(baseline: FloatArray, current: FloatArray, alpha: Float) {
        val keep = 1f - alpha
        for (i in baseline.indices) {
            baseline[i] = baseline[i] * keep + current[i] * alpha
        }
    }

    private fun snapshot(
        motionScore: Float,
        occupancyScore: Float,
        meanLuma: Float,
        nowMillis: Long,
    ): PresenceSnapshot = PresenceSnapshot(
        state = state,
        motionScore = motionScore,
        occupancyScore = occupancyScore,
        meanLuma = meanLuma,
        lastActiveAtMillis = lastActiveAtMillis,
        updatedAtMillis = nowMillis,
    )
}
