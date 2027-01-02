package app.organicmaps.custom.track

import android.content.Context
import java.io.File

class TrackStore(context: Context) {
    private val dir = File(context.filesDir, "tracks").apply { mkdirs() }

    fun list(): List<File> =
        dir.listFiles()?.filter { it.extension.equals("gpx", ignoreCase = true) }?.sortedByDescending { it.lastModified() }
            .orEmpty()

    fun save(track: GpxTrack): File {
        val safe = track.name.replace(Regex("[^A-Za-z0-9._-]+"), "_").ifBlank { "track" }
        val file = File(dir, "$safe-${System.currentTimeMillis()}.gpx")
        file.writeText(GpxCodec.write(track))
        return file
    }

    fun read(file: File): GpxTrack = GpxCodec.read(file.readText())

    fun delete(file: File) {
        file.delete()
    }

    fun recolor(file: File, color: String): File = rewrite(file, read(file).copy(color = color))

    fun rewrite(file: File, track: GpxTrack): File {
        file.writeText(GpxCodec.write(track))
        return file
    }

    fun journalFile(): File = File(dir, "recording.live")
}
