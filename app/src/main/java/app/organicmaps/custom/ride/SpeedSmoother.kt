package app.organicmaps.custom.ride

import kotlin.math.abs
import kotlin.math.exp

/**
 * Critically damped speed needle. Frame updates ease toward the target with no overshoot.
 * The digital readout uses hysteresis so it does not flicker between two integers.
 */
class SpeedSmoother(
    private val timeConstantMs: Float = 320f,
) {
    var needleMps: Float = 0f
        private set
    var shownKmh: Int = 0
        private set
    private var targetMps: Float = 0f
    private var lastFixMs: Long = 0
    private var lastFixSpeed: Float = 0f
    private var accelMps2: Float = 0f

    fun onSpeed(speedMps: Float, timeMs: Long) {
        val speed = speedMps.coerceAtLeast(0f)
        if (lastFixMs > 0L) {
            val dt = ((timeMs - lastFixMs).coerceAtLeast(1)) / 1000f
            val instant = (speed - lastFixSpeed) / dt
            accelMps2 = accelMps2 * 0.6f + instant * 0.4f
        }
        lastFixSpeed = speed
        lastFixMs = timeMs
        targetMps = speed
    }

    fun frame(nowMs: Long, dtMs: Float): Float {
        val dt = dtMs.coerceIn(1f, 50f)
        var predicted = targetMps
        if (lastFixMs > 0L) {
            val age = ((nowMs - lastFixMs).coerceIn(0, 1200)) / 1000f
            predicted = (targetMps + accelMps2 * age).coerceAtLeast(0f)
            // Decay the extrapolation back toward the last GPS speed so it cannot drift.
            val decay = exp(-age / 0.8f)
            predicted = targetMps + (predicted - targetMps) * decay
        }
        val alpha = 1f - exp(-dt / timeConstantMs)
        val next = needleMps + (predicted - needleMps) * alpha
        // Critically damped approach cannot cross the target.
        needleMps = if (predicted >= needleMps) next.coerceAtMost(predicted) else next.coerceAtLeast(predicted)
        updateReadout()
        return needleMps
    }

    private fun updateReadout() {
        val kmh = needleMps * 3.6f
        if (abs(kmh - shownKmh) >= 0.6f) {
            shownKmh = kmh.toInt()
        }
    }
}
