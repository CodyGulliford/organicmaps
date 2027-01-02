package app.organicmaps.custom.ride

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

data class Fix(
    val lat: Double,
    val lon: Double,
    val bearingDeg: Float,
    val speedMps: Float,
    val timeMs: Long,
    val ele: Double? = null,
    val fixTimeMs: Long = timeMs,
)

/**
 * Glides the arrow between GPS fixes at display rate.
 * A new fix starts from the position already on screen, so the arrow does not snap back.
 * If the next fix is late, the last speed and bearing carry the arrow forward briefly.
 */
class MotionInterpolator {
    private var shown: Fix? = null
    private var from: Fix? = null
    private var to: Fix? = null
    private var animStartMs: Long = 0
    private var durationMs: Long = 1000
    private var filteredBearing: Float = 0f
    private var lastSampleMs: Long = 0
    private var lastIntervalMs: Long = 1000

    fun onFix(fix: Fix) {
        val previous = to
        from = shown ?: previous ?: fix
        to = fix
        animStartMs = fix.timeMs
        if (previous != null) {
            lastIntervalMs = (fix.timeMs - previous.timeMs).coerceIn(200, 2500)
        }
        durationMs = lastIntervalMs
        if (shown == null) {
            filteredBearing = fix.bearingDeg
            shown = fix
        }
    }

    fun sample(nowMs: Long): Fix? {
        val start = from ?: return shown
        val end = to ?: return shown
        if (lastSampleMs == nowMs && shown != null) return shown

        val raw = if (durationMs <= 1) 1f else ((nowMs - animStartMs).toFloat() / durationMs.toFloat())
        val t = smooth(raw.coerceIn(0f, 1f))
        var lat = start.lat + (end.lat - start.lat) * t
        var lon = start.lon + (end.lon - start.lon) * t
        val speed = start.speedMps + (end.speedMps - start.speedMps) * t
        var bearing = lerpAngle(start.bearingDeg, end.bearingDeg, t)

        if (raw > 1f && end.speedMps > 0.6f) {
            val extraMs = (nowMs - animStartMs - durationMs).coerceIn(0, 1200)
            val projected = project(end.lat, end.lon, end.bearingDeg, end.speedMps, extraMs / 1000.0)
            lat = projected.first
            lon = projected.second
            bearing = end.bearingDeg
        }

        val dt = if (lastSampleMs == 0L) 16L else (nowMs - lastSampleMs).coerceIn(1, 100)
        val tau = if (speed < 1.5f) 450.0 else 120.0
        val alpha = (1.0 - exp(-dt / tau)).toFloat()
        filteredBearing = lerpAngle(filteredBearing, bearing, alpha)
        lastSampleMs = nowMs

        val out = Fix(lat, lon, filteredBearing, speed, nowMs)
        shown = out
        return out
    }

    companion object {
        fun smooth(t: Float): Float = t * t * (3f - 2f * t)

        fun lerpAngle(from: Float, to: Float, t: Float): Float {
            val delta = ((to - from + 540f) % 360f) - 180f
            return (from + delta * t + 360f) % 360f
        }

        fun project(lat: Double, lon: Double, bearingDeg: Float, speedMps: Float, seconds: Double): Pair<Double, Double> {
            val distance = speedMps * seconds
            val bearing = Math.toRadians(bearingDeg.toDouble())
            val dLat = (distance * cos(bearing)) / 111_320.0
            val dLon = (distance * sin(bearing)) / (111_320.0 * cos(Math.toRadians(lat)).coerceAtLeast(0.2))
            return lat + dLat to lon + dLon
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
