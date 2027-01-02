package app.organicmaps.custom.track

import android.graphics.Color
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import app.organicmaps.custom.map.MapStyle
import app.organicmaps.custom.region.RegionStore
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

class TrackEditActivity : AppCompatActivity() {
    private lateinit var mapView: MapView
    private lateinit var slider: RangeSliderView
    private lateinit var summary: TextView
    private var points: List<TrackPoint> = emptyList()
    private var mode: String = MODE_TRIM

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra(EXTRA_PATH) ?: return finish()
        mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_TRIM
        points = TrackStore(this).read(java.io.File(path)).points
        if (points.size < 2) return finish()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#101418"))
        }
        mapView = MapView(this)
        summary = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 16f
            setPadding(24, 16, 24, 8)
        }
        slider = RangeSliderView(this).apply {
            maxIndex = points.lastIndex
            startIndex = 0
            endIndex = points.lastIndex
            single = mode == MODE_SPLIT
            if (single) {
                startIndex = 1
                endIndex = points.size / 2
            }
            onChange = { refresh() }
        }
        val buttons = LinearLayout(this)
        buttons.addView(Button(this).apply {
            text = "Apply"
            setOnClickListener {
                setResult(
                    RESULT_OK,
                    intent.putExtra(EXTRA_START, slider.startIndex).putExtra(EXTRA_END, slider.endIndex),
                )
                finish()
            }
        })
        buttons.addView(Button(this).apply {
            text = "Cancel"
            setOnClickListener {
                setResult(RESULT_CANCELED)
                finish()
            }
        })
        root.addView(mapView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(summary)
        root.addView(slider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 96))
        root.addView(buttons)
        setContentView(root)

        mapView.onCreate(savedInstanceState)
        mapView.getMapAsync { map ->
            map.setStyle(Style.Builder().fromJson(MapStyle.json(RegionStore(this).activeFile()))) { style ->
                style.addSource(GeoJsonSource("full"))
                style.addSource(GeoJsonSource("sel"))
                style.addLayer(LineLayer("full", "full").withProperties(lineColor(Color.GRAY), lineWidth(4f)))
                style.addLayer(LineLayer("sel", "sel").withProperties(lineColor(Color.parseColor("#E53935")), lineWidth(7f)))
                val bounds = LatLngBounds.Builder()
                points.forEach { bounds.include(LatLng(it.lat, it.lon)) }
                map.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds.build(), 48))
                refresh()
            }
        }
    }

    private fun refresh() {
        val start = if (slider.single) 0 else slider.startIndex
        val end = slider.endIndex
        val selected = points.subList(start.coerceAtMost(points.lastIndex), (end + 1).coerceAtMost(points.size))
        val stats = TrackEdit.stats(selected)
        val label = when (mode) {
            MODE_DELETE -> "Remove"
            MODE_SPLIT -> "Split at"
            else -> "Keep"
        }
        summary.text = "$label ${"%.2f".format(stats.distanceM / 1000.0)} km · ${stats.durationMs / 1000} s"
        mapView.getMapAsync { map ->
            val style = map.style ?: return@getMapAsync
            style.getSourceAs<GeoJsonSource>("full")?.setGeoJson(line(points))
            style.getSourceAs<GeoJsonSource>("sel")?.setGeoJson(line(selected))
        }
    }

    private fun line(part: List<TrackPoint>): FeatureCollection {
        if (part.size < 2) return FeatureCollection.fromFeatures(emptyArray())
        val coords = part.map { Point.fromLngLat(it.lon, it.lat) }
        return FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(coords)))
    }

    override fun onStart() { super.onStart(); mapView.onStart() }
    override fun onResume() { super.onResume(); mapView.onResume() }
    override fun onPause() { mapView.onPause(); super.onPause() }
    override fun onStop() { mapView.onStop(); super.onStop() }
    override fun onDestroy() { mapView.onDestroy(); super.onDestroy() }

    companion object {
        const val EXTRA_PATH = "path"
        const val EXTRA_MODE = "mode"
        const val EXTRA_START = "start"
        const val EXTRA_END = "end"
        const val MODE_TRIM = "trim"
        const val MODE_DELETE = "delete"
        const val MODE_SPLIT = "split"
    }
}
