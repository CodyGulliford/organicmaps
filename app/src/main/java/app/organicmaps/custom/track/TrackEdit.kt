package app.organicmaps.custom.track

import kotlin.math.max

data class TrackStats(
    val distanceM: Double,
    val durationMs: Long,
    val movingMs: Long,
    val avgSpeedMps: Double,
    val maxSpeedMps: Double,
    val elevationGainM: Double?,
)

object TrackEdit {
    fun trim(points: List<TrackPoint>, startIndex: Int, endIndex: Int): List<TrackPoint> {
        if (points.isEmpty()) return points
        val start = startIndex.coerceIn(0, points.lastIndex)
        val end = endIndex.coerceIn(start, points.lastIndex)
        return points.subList(start, end + 1)
    }

    fun deleteSection(points: List<TrackPoint>, startIndex: Int, endIndex: Int): List<TrackPoint> {
        if (points.isEmpty()) return points
        val start = startIndex.coerceIn(0, points.lastIndex)
        val end = endIndex.coerceIn(start, points.lastIndex)
        return points.filterIndexed { index, _ -> index < start || index > end }
    }

    fun split(points: List<TrackPoint>, index: Int): Pair<List<TrackPoint>, List<TrackPoint>> {
        if (points.size < 2) return points to emptyList()
        val at = index.coerceIn(1, points.lastIndex)
        return points.subList(0, at + 1) to points.subList(at, points.size)
    }

    fun merge(first: List<TrackPoint>, second: List<TrackPoint>): List<TrackPoint> = first + second

    fun selection(points: List<TrackPoint>, startIndex: Int, endIndex: Int): TrackStats {
        if (points.isEmpty()) return stats(points)
        val start = startIndex.coerceIn(0, points.lastIndex)
        val end = endIndex.coerceIn(start, points.lastIndex)
        return stats(points.subList(start, end + 1))
    }

    fun stats(points: List<TrackPoint>): TrackStats {
        if (points.size < 2) return TrackStats(0.0, 0, 0, 0.0, 0.0, null)
        var distance = 0.0
        var moving = 0L
        var maxSpeed = 0.0
        var gain = 0.0
        var hasEle = false
        var anchorEle: Double? = points.firstOrNull { it.ele != null }?.ele
        if (anchorEle != null) hasEle = true
        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            val segment = TrackGuide.meters(a.lat, a.lon, b.lat, b.lon)
            distance += segment
            val dt = ((b.timeMs ?: 0L) - (a.timeMs ?: 0L)).coerceAtLeast(0L)
            val recorded = b.speedMps?.toDouble()
            if (dt > 0 || recorded != null) {
                val speed = recorded ?: (segment / (dt / 1000.0))
                maxSpeed = max(maxSpeed, speed)
                if (speed >= 0.8) moving += dt
            }
            if (b.ele != null) {
                hasEle = true
                val base = anchorEle
                if (base == null) {
                    anchorEle = b.ele
                } else if (b.ele - base >= 3.0) {
                    gain += b.ele - base
                    anchorEle = b.ele
                } else if (base - b.ele >= 3.0) {
                    anchorEle = b.ele
                }
            }
        }
        val duration = ((points.last().timeMs ?: 0L) - (points.first().timeMs ?: 0L)).coerceAtLeast(0L)
        val avg = if (duration > 0) distance / (duration / 1000.0) else 0.0
        return TrackStats(distance, duration, moving, avg, maxSpeed, if (hasEle) gain else null)
    }
}
