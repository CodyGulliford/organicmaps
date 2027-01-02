package app.organicmaps.custom.track

data class TrackPoint(
    val lat: Double,
    val lon: Double,
    val ele: Double? = null,
    val timeMs: Long? = null,
    val speedMps: Float? = null,
)

data class GpxTrack(
    val name: String,
    val color: String,
    val points: List<TrackPoint>,
    val notes: String = "",
    val visible: Boolean = true,
)

object GpxCodec {
    private val trkpt = Regex(
        """<trkpt\s+lat="([^"]+)"\s+lon="([^"]+)"\s*>(.*?)</trkpt>""",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
    )
    private val ele = Regex("""<ele>([^<]+)</ele>""", RegexOption.IGNORE_CASE)
    private val time = Regex("""<time>([^<]+)</time>""", RegexOption.IGNORE_CASE)
    private val name = Regex("""<name>([^<]*)</name>""", RegexOption.IGNORE_CASE)
    private val color = Regex("""<(?:dualsport|lean):color>([^<]+)</(?:dualsport|lean):color>""", RegexOption.IGNORE_CASE)
    private val notes = Regex("""<desc>([^<]*)</desc>""", RegexOption.IGNORE_CASE)
    private val speed = Regex("""<dualsport:speed>([^<]+)</dualsport:speed>""", RegexOption.IGNORE_CASE)

    fun write(track: GpxTrack): String {
        val body = StringBuilder()
        body.append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        body.append(
            """<gpx version="1.1" creator="Dual Sport" xmlns="http://www.topografix.com/GPX/1/1" xmlns:dualsport="https://dualsport.app/gpx">""",
        ).append('\n')
        body.append("  <trk>\n")
        body.append("    <name>").append(escape(track.name)).append("</name>\n")
        if (track.notes.isNotBlank()) body.append("    <desc>").append(escape(track.notes)).append("</desc>\n")
        body.append("    <extensions><dualsport:color>").append(escape(track.color)).append("</dualsport:color></extensions>\n")
        body.append("    <trkseg>\n")
        for (point in track.points) {
            body.append("      <trkpt lat=\"").append(point.lat).append("\" lon=\"").append(point.lon).append("\">")
            if (point.ele != null) body.append("<ele>").append(point.ele).append("</ele>")
            if (point.timeMs != null) body.append("<time>").append(iso(point.timeMs)).append("</time>")
            if (point.speedMps != null) body.append("<extensions><dualsport:speed>").append(point.speedMps).append("</dualsport:speed></extensions>")
            body.append("</trkpt>\n")
        }
        body.append("    </trkseg>\n  </trk>\n</gpx>\n")
        return body.toString()
    }

    fun read(xml: String): GpxTrack {
        val trackName = name.find(xml)?.groupValues?.get(1)?.trim().orEmpty().ifEmpty { "Imported track" }
        val trackColor = color.find(xml)?.groupValues?.get(1)?.trim().orEmpty().ifEmpty { "#FFCC00" }
        val trackNotes = notes.find(xml)?.groupValues?.get(1)?.trim().orEmpty()
        val points = trkpt.findAll(xml).map { match ->
            val inner = match.groupValues[3]
            TrackPoint(
                lat = match.groupValues[1].toDouble(),
                lon = match.groupValues[2].toDouble(),
                ele = ele.find(inner)?.groupValues?.get(1)?.toDoubleOrNull(),
                timeMs = time.find(inner)?.groupValues?.get(1)?.let { parseIso(it) },
                speedMps = speed.find(inner)?.groupValues?.get(1)?.toFloatOrNull(),
            )
        }.toList()
        return GpxTrack(trackName, trackColor, points, trackNotes)
    }

    private fun escape(value: String): String =
        value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun iso(timeMs: Long): String {
        val instant = java.time.Instant.ofEpochMilli(timeMs)
        return java.time.format.DateTimeFormatter.ISO_INSTANT.format(instant)
    }

    private fun parseIso(value: String): Long? =
        runCatching { java.time.Instant.parse(value).toEpochMilli() }.getOrNull()
}
