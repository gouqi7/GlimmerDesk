package app.screenclock.data.camera

import java.nio.ByteBuffer

/** An owned grayscale frame in sensor order. Rotate clockwise to display it upright; not mirrored. */
internal data class FrontCameraFrame(
    val width: Int,
    val height: Int,
    val rotationDegrees: Int,
    val timestampNanos: Long,
    val luma: ByteArray,
)

/** Runs on a single analysis thread. Process inline, or conflate to the latest frame if dispatching. */
internal fun interface FrontCameraFrameConsumer {
    fun onFrame(frame: FrontCameraFrame)
}

/** Copies just the Y plane, without row padding or chroma. ImageReader need not expose final-row padding. */
internal fun copyLuma(
    source: ByteBuffer,
    width: Int,
    height: Int,
    rowStride: Int,
    pixelStride: Int,
): ByteArray {
    val buffer = source.duplicate()
    val start = buffer.position()
    return ByteArray(width * height).also { output ->
        for (y in 0 until height) {
            val row = start + y * rowStride
            if (pixelStride == 1) {
                buffer.position(row)
                buffer.get(output, y * width, width)
            } else {
                for (x in 0 until width) output[y * width + x] = buffer.get(row + x * pixelStride)
            }
        }
    }
}

internal fun shouldSampleFrontFrame(previousNanos: Long?, nowNanos: Long): Boolean =
    previousNanos == null || nowNanos - previousNanos >= 500_000_000L
