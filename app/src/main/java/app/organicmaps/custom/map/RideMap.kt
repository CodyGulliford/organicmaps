package app.organicmaps.custom.map

import android.content.Context
import android.graphics.Color
import app.organicmaps.custom.ride.Fix
import app.organicmaps.custom.ride.MotionInterpolator
import app.organicmaps.custom.track.GpxTrack
import app.organicmaps.custom.track.TrackPoint
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import java.io.File

enum class ViewMode { NORTH, HEADING, FOLLOW_3D }

enum class ZoomPreset(val zoom: Double) { CLOSE(17.0), MEDIUM(15.5), FAR(13.5) }

class RideMap(
    private val context: Context,
    val mapView: MapView,
) {
    private var map: MapLibreMap? = null
    private val interpolator = MotionInterpolator()
    var mode: ViewMode = ViewMode.FOLLOW_3D
        private set
    private var guideLine: List<Pair<Double, Double>> = emptyList()
    private var highlight: List<app.organicmaps.custom.track.TrackPoint> = emptyList()
    var preset: ZoomPreset = ZoomPreset.MEDIUM
        private set
    var follow: Boolean = true
        private set
    private var lastCameraMs = 0L
    private var styleReady = false
    private var stableLeft = 0
    private var stableTop = 0
    private var stableRight = 0
    private var stableBottom = 0
    private var appliedPadding: FollowPadding? = null
    var onFollowChanged: ((Boolean) -> Unit)? = null

    fun start(saved: android.os.Bundle?) {
        mapView.onCreate(saved)
    }

    fun load(mapFile: File?, tracks: List<GpxTrack>, onReady: () -> Unit) {
        mapView.getMapAsync { ready ->
            map = ready
            ready.uiSettings.isAttributionEnabled = false
            ready.uiSettings.isLogoEnabled = false
            ready.uiSettings.isCompassEnabled = false
            ready.uiSettings.isRotateGesturesEnabled = true
            ready.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                    setFollow(false)
                }
            }
            ready.setStyle(Style.Builder().fromJson(MapStyle.json(mapFile))) { style ->
                styleReady = true
                ensureOverlays(style)
                drawTracks(tracks)
                applyFollowPadding()
                applyCamera(interpolator.sample(System.currentTimeMillis()), force = true)
                onReady()
            }
        }
    }

    fun onFix(fix: Fix) {
        interpolator.onFix(fix)
    }

    fun tick(nowMs: Long) {
        val sample = interpolator.sample(nowMs) ?: return
        drawArrow(sample)
        if (follow) {
            applyFollowPadding()
            applyCamera(sample, force = false)
            lastCameraMs = nowMs
        }
    }

    fun setStableInsets(left: Int, top: Int, right: Int, bottom: Int) {
        stableLeft = left
        stableTop = top
        stableRight = right
        stableBottom = bottom
        appliedPadding = null
        applyFollowPadding()
    }

    private fun applyFollowPadding() {
        val ready = map ?: return
        val width = mapView.width
        val height = mapView.height
        if (width <= 0 || height <= 0) return
        val padding = FollowCamera.padding(width, height, mode, stableLeft, stableTop, stableRight, stableBottom)
        if (padding == appliedPadding) return
        ready.setPadding(padding.left, padding.top, padding.right, padding.bottom)
        appliedPadding = padding
    }

    private fun setFollow(enabled: Boolean) {
        if (follow == enabled) return
        follow = enabled
        onFollowChanged?.invoke(enabled)
    }

    fun setMode(next: ViewMode) {
        mode = next
        appliedPadding = null
        setFollow(true)
        applyFollowPadding()
        applyCamera(interpolator.sample(System.currentTimeMillis()), force = true)
    }

    fun cycleView() {
        mode = when (mode) {
            ViewMode.NORTH -> ViewMode.HEADING
            ViewMode.HEADING -> ViewMode.FOLLOW_3D
            ViewMode.FOLLOW_3D -> ViewMode.NORTH
        }
        appliedPadding = null
        setFollow(true)
        applyFollowPadding()
        applyCamera(interpolator.sample(System.currentTimeMillis()), force = true)
    }

    fun modeLabel(): String = when (mode) {
        ViewMode.NORTH -> "North"
        ViewMode.HEADING -> "Head"
        ViewMode.FOLLOW_3D -> "3D"
    }

    fun drawGuide(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double, path: List<app.organicmaps.custom.track.TrackPoint>) {
        guideLine = listOf(fromLat to fromLon, toLat to toLon)
        highlight = path
        val style = map?.style ?: return
        val guide = style.getSourceAs<GeoJsonSource>("guide") ?: return
        guide.setGeoJson(line(listOf(
            app.organicmaps.custom.track.TrackPoint(fromLat, fromLon),
            app.organicmaps.custom.track.TrackPoint(toLat, toLon),
        )))
        style.getSourceAs<GeoJsonSource>("highlight")?.setGeoJson(line(path))
    }

    fun clearGuide() {
        guideLine = emptyList()
        highlight = emptyList()
        val style = map?.style ?: return
        style.getSourceAs<GeoJsonSource>("guide")?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
        style.getSourceAs<GeoJsonSource>("highlight")?.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
    }

    fun cycleZoom() {
        preset = when (preset) {
            ZoomPreset.CLOSE -> ZoomPreset.MEDIUM
            ZoomPreset.MEDIUM -> ZoomPreset.FAR
            ZoomPreset.FAR -> ZoomPreset.CLOSE
        }
        setFollow(true)
        applyCamera(interpolator.sample(System.currentTimeMillis()), force = true)
    }

    fun zoomBy(delta: Double) {
        val current = map ?: return
        val next = (current.cameraPosition.zoom + delta).coerceIn(3.0, 20.0)
        preset = ZoomPreset.entries.minBy { kotlin.math.abs(it.zoom - next) }
        current.moveCamera(CameraUpdateFactory.zoomTo(next))
        if (follow) applyCamera(interpolator.sample(System.currentTimeMillis()), force = true)
    }

    fun setMapPadding(left: Int, top: Int, right: Int, bottom: Int) {
        setStableInsets(left, top, right, bottom)
    }

    fun recenter() {
        setFollow(true)
        applyFollowPadding()
        applyCamera(interpolator.sample(System.currentTimeMillis()), force = true)
    }

    fun drawTracks(tracks: List<GpxTrack>) {
        val style = map?.style ?: return
        if (!styleReady) return
        tracks.forEachIndexed { index, track ->
            val id = "saved-$index"
            val source = style.getSourceAs<GeoJsonSource>(id) ?: GeoJsonSource(id).also { style.addSource(it) }
            source.setGeoJson(line(track.points))
            if (style.getLayer(id) == null) {
                style.addLayer(
                    LineLayer(id, id).withProperties(
                        lineColor(Color.parseColor(track.color)),
                        lineWidth(4f),
                    ),
                )
            } else {
                style.getLayerAs<LineLayer>(id)?.setProperties(lineColor(Color.parseColor(track.color)))
            }
        }
    }

    fun drawLive(points: List<TrackPoint>) {
        val style = map?.style ?: return
        val source = style.getSourceAs<GeoJsonSource>("live") ?: return
        source.setGeoJson(line(points))
    }

    private fun ensureOverlays(style: Style) {
        if (style.getSource("arrow") == null) {
            style.addSource(GeoJsonSource("arrow"))
            style.addSource(GeoJsonSource("live"))
            style.addSource(GeoJsonSource("guide"))
            style.addSource(GeoJsonSource("highlight"))
            style.addLayer(
                LineLayer("live", "live").withProperties(lineColor(Color.parseColor("#FFCC00")), lineWidth(5f)),
            )
            style.addLayer(
                LineLayer("highlight", "highlight").withProperties(lineColor(Color.parseColor("#E53935")), lineWidth(7f)),
            )
            style.addLayer(
                LineLayer("guide", "guide").withProperties(lineColor(Color.parseColor("#1E88E5")), lineWidth(4f)),
            )
            style.addLayer(
                CircleLayer("arrow", "arrow").withProperties(
                    circleRadius(9f),
                    circleColor(Color.parseColor("#1565C0")),
                    circleStrokeColor(Color.WHITE),
                    circleStrokeWidth(3f),
                ),
            )
        }
    }

    private fun drawArrow(fix: Fix) {
        val style = map?.style ?: return
        style.getSourceAs<GeoJsonSource>("arrow")
            ?.setGeoJson(Feature.fromGeometry(Point.fromLngLat(fix.lon, fix.lat)))
    }

    private fun applyCamera(fix: Fix?, force: Boolean) {
        val ready = map ?: return
        val target = fix ?: return
        val tilt = if (mode == ViewMode.FOLLOW_3D) 50.0 else 0.0
        val bearing = if (mode == ViewMode.NORTH) 0.0 else target.bearingDeg.toDouble()
        val position = CameraPosition.Builder()
            .target(LatLng(target.lat, target.lon))
            .zoom(preset.zoom)
            .tilt(tilt)
            .bearing(bearing)
            .build()
        if (force) ready.moveCamera(CameraUpdateFactory.newCameraPosition(position))
        else ready.moveCamera(CameraUpdateFactory.newCameraPosition(position))
    }

    private fun line(points: List<TrackPoint>): FeatureCollection {
        if (points.size < 2) return FeatureCollection.fromFeatures(emptyArray())
        val coords = points.map { Point.fromLngLat(it.lon, it.lat) }
        return FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(coords)))
    }

    fun onStart() = mapView.onStart()
    fun onResume() = mapView.onResume()
    fun onPause() = mapView.onPause()
    fun onStop() = mapView.onStop()
    fun onDestroy() = mapView.onDestroy()
    fun onLowMemory() = mapView.onLowMemory()
}
