package app.organicmaps.custom.track

import app.organicmaps.custom.ride.Fix
import app.organicmaps.custom.ride.MotionInterpolator

/**
 * Keeps a point when the rider has moved far enough or enough time has passed.
 * Callers write the returned snapshot on a background thread.
 */
class TrackRecorder(
    private val minDistanceM: Double = 4.0,
    private val minIntervalMs: Long = 1000,
) {
    private val points = mutableListOf<TrackPoint>()
    private var lastFix: Fix? = null
    var recording: Boolean = false
        private set

    fun start() {
        points.clear()
        lastFix = null
        recording = true
    }

    fun stop(): List<TrackPoint> {
        recording = false
        return points.toList()
    }

    fun onFix(fix: Fix): Boolean {
        if (!recording) return false
        val previous = lastFix
        if (previous != null) {
            val moved = MotionInterpolator.distanceMeters(previous, fix)
            val waited = fix.timeMs - previous.timeMs
            if (moved < minDistanceM && waited < minIntervalMs) return false
        }
        lastFix = fix
        points.add(TrackPoint(fix.lat, fix.lon, timeMs = fix.timeMs))
        return true
    }

    fun snapshot(): List<TrackPoint> = points.toList()
}
