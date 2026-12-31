package app.organicmaps.custom.track

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class TrackHit(
    val lat: Double,
    val lon: Double,
    val segmentIndex: Int,
    val distanceAlongM: Double,
    val offTrackM: Double,
)

data class GuideState(
    val targetLat: Double,
    val targetLon: Double,
    val bearingDeg: Float,
    val distanceM: Double,
    val remainingM: Double,
    val offTrackM: Double,
    val onTrack: Boolean,
    val warning: Boolean,
)

/**
 * Offline guidance to a saved track. No routing server is used.
 * The rider is guided to the nearest point or the start, then along the recorded line.
 */
object TrackGuide {
    const val ON_TRACK_M = 30.0
    const val WARN_M = 40.0

    fun lengthM(points: List<TrackPoint>): Double {
        var total = 0.0
        for (i in 1 until points.size) total += meters(points[i - 1], points[i])
        return total
    }

    fun nearest(points: List<TrackPoint>, lat: Double, lon: Double): TrackHit? {
        if (points.isEmpty()) return null
        if (points.size == 1) {
            val only = points[0]
            return TrackHit(only.lat, only.lon, 0, 0.0, meters(lat, lon, only.lat, only.lon))
        }
        var best: TrackHit? = null
        var walked = 0.0
        for (i in 0 until points.size - 1) {
            val a = points[i]
            val b = points[i + 1]
            val seg = meters(a, b)
            val hit = project(a, b, lat, lon)
            val along = walked + seg * hit.third
            val candidate = TrackHit(hit.first, hit.second, i, along, meters(lat, lon, hit.first, hit.second))
            if (best == null || candidate.offTrackM < best.offTrackM) best = candidate
            walked += seg
        }
        return best
    }

    fun guide(
        points: List<TrackPoint>,
        lat: Double,
        lon: Double,
        toStart: Boolean,
        following: Boolean,
    ): GuideState? {
        if (points.isEmpty()) return null
        val hit = nearest(points, lat, lon) ?: return null
        val total = lengthM(points)
        val target = if (!following && toStart) points.first() else if (!following) {
            TrackPoint(hit.lat, hit.lon)
        } else {
            points.last()
        }
        val onTrack = hit.offTrackM <= ON_TRACK_M
        val remaining = if (following || onTrack) (total - hit.distanceAlongM).coerceAtLeast(0.0) else {
            meters(lat, lon, target.lat, target.lon)
        }
        val aimLat = if (following) hit.lat else target.lat
        val aimLon = if (following) {
            // Aim a short way ahead along the track so the arrow points down the line.
            val ahead = pointAlong(points, hit.distanceAlongM + 25.0)
            ahead.lon
        } else target.lon
        val aimLatFinal = if (following) pointAlong(points, hit.distanceAlongM + 25.0).lat else aimLat
        return GuideState(
            targetLat = if (following) hit.lat else target.lat,
            targetLon = if (following) hit.lon else target.lon,
            bearingDeg = bearing(lat, lon, aimLatFinal, aimLon),
            distanceM = meters(lat, lon, if (following) hit.lat else target.lat, if (following) hit.lon else target.lon),
            remainingM = remaining,
            offTrackM = hit.offTrackM,
            onTrack = onTrack,
            warning = following && hit.offTrackM > WARN_M,
        )
    }

    fun pointAlong(points: List<TrackPoint>, distanceM: Double): TrackPoint {
        if (points.isEmpty()) return TrackPoint(0.0, 0.0)
        var left = distanceM.coerceAtLeast(0.0)
        for (i in 0 until points.size - 1) {
            val seg = meters(points[i], points[i + 1])
            if (left <= seg || i == points.size - 2) {
                val t = if (seg < 0.01) 0.0 else (left / seg).coerceIn(0.0, 1.0)
                return TrackPoint(
                    points[i].lat + (points[i + 1].lat - points[i].lat) * t,
                    points[i].lon + (points[i + 1].lon - points[i].lon) * t,
                )
            }
            left -= seg
        }
        return points.last()
    }

    fun bearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dLon = Math.toRadians(lon2 - lon1)
        val y = sin(dLon) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dLon)
        return ((Math.toDegrees(atan2(y, x)) + 360.0) % 360.0).toFloat()
    }

    private fun project(a: TrackPoint, b: TrackPoint, lat: Double, lon: Double): Triple<Double, Double, Double> {
        val ax = 0.0
        val ay = 0.0
        val bx = east(a, b)
        val by = north(a, b)
        val px = east(a.lat, a.lon, lat, lon)
        val py = north(a.lat, a.lon, lat, lon)
        val len2 = bx * bx + by * by
        val t = if (len2 < 1e-6) 0.0 else ((px - ax) * bx + (py - ay) * by) / len2
        val u = t.coerceIn(0.0, 1.0)
        return Triple(a.lat + (b.lat - a.lat) * u, a.lon + (b.lon - a.lon) * u, u)
    }

    private fun meters(a: TrackPoint, b: TrackPoint) = meters(a.lat, a.lon, b.lat, b.lon)

    fun meters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        return hypot(east(lat1, lon1, lat2, lon2), north(lat1, lon1, lat2, lon2))
    }

    private fun east(a: TrackPoint, b: TrackPoint) = east(a.lat, a.lon, b.lat, b.lon)
    private fun north(a: TrackPoint, b: TrackPoint) = north(a.lat, a.lon, b.lat, b.lon)

    private fun east(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val mid = Math.toRadians((lat1 + lat2) / 2.0)
        return Math.toRadians(lon2 - lon1) * cos(mid) * 6371000.0
    }

    private fun north(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        return Math.toRadians(lat2 - lat1) * 6371000.0
    }
}
