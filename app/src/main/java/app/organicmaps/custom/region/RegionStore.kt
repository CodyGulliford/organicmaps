package app.organicmaps.custom.region

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class Region(
    val id: String,
    val title: String,
    val fileName: String,
    val url: String,
)

object RegionCatalog {
    val regions = listOf(
        Region(
            id = "nt",
            title = "Northern Territory",
            fileName = "northern-territory.mbtiles",
            url = "https://github.com/CodyGulliford/organicmaps/releases/download/custom-v11-play/northern-territory.mbtiles",
        ),
        Region(
            id = "au",
            title = "Australia",
            fileName = "australia.mbtiles",
            url = "https://github.com/CodyGulliford/organicmaps/releases/download/custom-v11-play/australia.mbtiles",
        ),
    )
}

class RegionStore(context: Context) {
    private val dir = File(context.filesDir, "maps").apply { mkdirs() }

    fun installed(): List<File> =
        dir.listFiles()?.filter { it.isFile && (it.name.endsWith(".mbtiles") || it.name.endsWith(".pmtiles")) }
            ?.sortedBy { it.name }
            .orEmpty()

    fun activeFile(): File? = installed().maxByOrNull { it.length() }

    fun destination(fileName: String): File = File(dir, fileName)

    fun importFile(source: File, fileName: String): File {
        val dest = destination(fileName)
        source.copyTo(dest, overwrite = true)
        return dest
    }

    fun download(region: Region, onProgress: (Long, Long) -> Unit): File {
        val dest = destination(region.fileName)
        val tmp = File(dir, region.fileName + ".part")
        val connection = (URL(region.url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 30_000
            readTimeout = 60_000
        }
        connection.inputStream.use { input ->
            tmp.outputStream().use { output ->
                val total = connection.contentLengthLong
                val buffer = ByteArray(64 * 1024)
                var copied = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    copied += read
                    onProgress(copied, total)
                }
            }
        }
        connection.disconnect()
        if (dest.exists()) dest.delete()
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
        }
        return dest
    }
}
