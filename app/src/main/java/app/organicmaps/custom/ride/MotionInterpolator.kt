package app.organicmaps.custom.ride

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

data class Fix(
    val lat: Double,
    val lon: Double,
    val bearingDeg: Float,
    val speedMps: Float,
    val timeMs: Long,
)

/**
 * Glides between GPS fixes over the measured fix interval so the arrow does not jump.
 */
class MotionInterpolator {
    private var from: Fix? = null
    private var to: Fix? = null
    private var durationMs: Long = 1000

    fun onFix(fix: Fix) {
        val previous = to
        from = previous ?: fix
        to = fix
        durationMs = if (previous == null) {
            1
        } else {
            (fix.timeMs - previous.timeMs).coerceIn(200, 2500)
        }
    }

    fun sample(nowMs: Long): Fix? {
        val start = from ?: return null
        val end = to ?: return start
        if (durationMs <= 1) return end
        val t = ((nowMs - end.timeMs).toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        // Fixes arrive at `end.timeMs`; animation runs forward from the previous fix.
        val elapsed = (nowMs - (end.timeMs - durationMs)).toFloat() / durationMs.toFloat()
        val u = elapsed.coerceIn(0f, 1f)
        @Suppress("UNUSED_VARIABLE")
        val unused = t
        return Fix(
            lat = start.lat + (end.lat - start.lat) * u,
            lon = start.lon + (end.lon - start.lon) * u,
            bearingDeg = lerpAngle(start.bearingDeg, end.bearingDeg, u),
            speedMps = start.speedMps + (end.speedMps - start.speedMps) * u,
            timeMs = nowMs,
        )
    }

    companion object {
        fun lerpAngle(from: Float, to: Float, t: Float): Float {
            val delta = ((to - from + 540f) % 360f) - 180f
            return (from + delta * t + 360f) % 360f
        }

        fun distanceMeters(a: Fix, b: Fix): Double {
            val r = 6371000.0
            val dLat = Math.toRadians(b.lat - a.lat)
            val dLon = Math.toRadians(b.lon - a.lon)
            val lat1 = Math.toRadians(a.lat)
            val lat2 = Math.toRadians(b.lat)
            val h = sin(dLat / 2) * sin(dLat / 2) +
                cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
            return 2 * r * atan2(Math.sqrt(h), Math.sqrt(1 - h))
        }
    }
}
