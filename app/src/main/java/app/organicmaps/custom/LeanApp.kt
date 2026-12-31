package app.organicmaps.custom

import android.app.Application
import org.maplibre.android.MapLibre

class LeanApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // MapLibre Native has no telemetry. Tiles are read from local files only.
        MapLibre.getInstance(this)
    }
}
