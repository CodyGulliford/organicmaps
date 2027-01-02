package app.organicmaps.custom.track

import java.io.File

/** Appends each recorded point immediately so a process kill does not lose the ride. */
class TrackJournal(private val file: File) {
    fun append(point: TrackPoint) {
        file.parentFile?.mkdirs()
        file.appendText("${point.lat},${point.lon},${point.ele ?: ""},${point.timeMs ?: ""},${point.speedMps ?: ""}\n")
    }

    fun read(): List<TrackPoint> {
        if (!file.exists()) return emptyList()
        return file.readLines().mapNotNull { line ->
            val parts = line.split(',')
            if (parts.size < 2) return@mapNotNull null
            TrackPoint(
                lat = parts[0].toDouble(),
                lon = parts[1].toDouble(),
                ele = parts.getOrNull(2)?.toDoubleOrNull(),
                timeMs = parts.getOrNull(3)?.toLongOrNull(),
                speedMps = parts.getOrNull(4)?.toFloatOrNull(),
            )
        }
    }

    fun clear() {
        if (file.exists()) file.delete()
    }

    fun exists(): Boolean = file.exists() && file.length() > 0
}
