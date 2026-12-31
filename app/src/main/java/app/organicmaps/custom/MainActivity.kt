package app.organicmaps.custom

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import app.organicmaps.custom.map.RideMap
import app.organicmaps.custom.region.RegionCatalog
import app.organicmaps.custom.region.RegionStore
import app.organicmaps.custom.ride.Fix
import app.organicmaps.custom.ride.LayoutMath
import app.organicmaps.custom.ride.RideBus
import app.organicmaps.custom.ride.RideService
import app.organicmaps.custom.track.GpxCodec
import app.organicmaps.custom.track.TrackStore
import org.maplibre.android.maps.MapView
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity(), RideBus.Listener {
    private lateinit var root: FrameLayout
    private lateinit var mapView: MapView
    private lateinit var rideMap: RideMap
    private lateinit var speed: TextView
    private lateinit var attribution: TextView
    private lateinit var buttons: LinearLayout
    private lateinit var recordButton: Button
    private val tracks = lazy { TrackStore(this) }
    private val regions = lazy { RegionStore(this) }
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var largeSpeed = false
    private var controlsHidden = false
    private var insetTop = 0
    private var insetBottom = 0
    private var insetLeft = 0
    private var insetRight = 0

    private val permission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        startRideService()
    }
    private val importGpx = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) io.execute { importTrack(uri) }
    }
    private val importMap = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) io.execute { importRegion(uri) }
    }

    private val frames = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            rideMap.tick(System.currentTimeMillis())
            rideMap.drawLive(RideBus.liveTrack)
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        largeSpeed = getSharedPreferences("lean", MODE_PRIVATE).getBoolean("large_speed", false)
        root = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#101418")) }
        mapView = MapView(this)
        rideMap = RideMap(this, mapView)
        speed = TextView(this).apply {
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#E6101418"))
            gravity = Gravity.CENTER
            text = "— km/h"
        }
        attribution = TextView(this).apply {
            text = getString(R.string.attribution)
            setTextColor(Color.parseColor("#222222"))
            setBackgroundColor(Color.parseColor("#F2FFFFFF"))
            textSize = 11f
            gravity = Gravity.CENTER_VERTICAL
            setPadding(12, 0, 12, 0)
        }
        buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#F2101418"))
            gravity = Gravity.CENTER
        }
        recordButton = addButton(getString(R.string.record)) { toggleRecord() }
        addButton(getString(R.string.zoom_in)) { rideMap.zoomBy(1.0) }
        addButton(getString(R.string.zoom_out)) { rideMap.zoomBy(-1.0) }
        addButton(getString(R.string.view)) { rideMap.cycleView() }
        addButton(getString(R.string.recenter)) { rideMap.recenter() }
        addButton(getString(R.string.settings)) { showSettings() }

        root.addView(mapView)
        root.addView(speed)
        root.addView(attribution)
        root.addView(buttons)
        setContentView(root)

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            insetTop = bars.top
            insetBottom = bars.bottom
            insetLeft = bars.left
            insetRight = bars.right
            layoutBands()
            insets
        }
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> layoutBands() }
        root.setOnClickListener {
            if (controlsHidden) {
                controlsHidden = false
                layoutBands()
            }
        }

        rideMap.start(savedInstanceState)
        reloadMap()
        askLocation()
    }

    override fun onFix(fix: Fix) {
        rideMap.onFix(fix)
        val kmh = (fix.speedMps * 3.6f).toInt()
        speed.text = "$kmh km/h"
        speed.textSize = if (largeSpeed) 64f else 28f
    }

    private fun layoutBands() {
        val width = root.width
        val height = root.height
        if (width == 0 || height == 0) return
        val density = resources.displayMetrics.density
        val bands = LayoutMath.bands(
            width = width,
            height = height,
            insetLeft = insetLeft,
            insetTop = insetTop,
            insetRight = insetRight,
            insetBottom = insetBottom,
            largeSpeedometer = largeSpeed,
            buttonHeight = (56 * density).toInt(),
            attributionHeight = (22 * density).toInt(),
            compactSpeedHeight = (64 * density).toInt(),
        )
        place(speed, insetLeft, bands.speedTop, width - insetLeft - insetRight, bands.speedHeight)
        place(mapView, 0, bands.mapTop, width, bands.mapHeight)
        place(attribution, insetLeft, bands.attributionTop, width - insetLeft - insetRight, bands.attributionBottom - bands.attributionTop)
        place(buttons, insetLeft, bands.buttonsTop, width - insetLeft - insetRight, bands.buttonsBottom - bands.buttonsTop)
        val visibility = if (controlsHidden) View.GONE else View.VISIBLE
        buttons.visibility = visibility
        attribution.visibility = visibility
    }

    private fun place(view: View, left: Int, top: Int, width: Int, height: Int) {
        val params = FrameLayout.LayoutParams(width.coerceAtLeast(1), height.coerceAtLeast(1))
        params.leftMargin = left
        params.topMargin = top
        view.layoutParams = params
    }

    private fun addButton(label: String, click: () -> Unit): Button {
        val button = Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { click() }
        }
        buttons.addView(button, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        return button
    }

    private fun askLocation() {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (fine) {
            startRideService()
            return
        }
        val needed = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        if (Build.VERSION.SDK_INT >= 33) needed.add(Manifest.permission.POST_NOTIFICATIONS)
        permission.launch(needed.toTypedArray())
    }

    private fun startRideService() {
        ContextCompat.startForegroundService(this, Intent(this, RideService::class.java))
    }

    private fun toggleRecord() {
        val action = if (RideBus.recording) RideService.ACTION_STOP_RECORD else RideService.ACTION_START_RECORD
        startService(Intent(this, RideService::class.java).setAction(action))
        recordButton.text = if (RideBus.recording) getString(R.string.record) else getString(R.string.stop)
        main.postDelayed({
            recordButton.text = if (RideBus.recording) getString(R.string.stop) else getString(R.string.record)
            reloadTracks()
        }, 300)
    }

    private fun reloadMap() {
        val file = regions.value.activeFile()
        val saved = tracks.value.list().map { tracks.value.read(it) }
        rideMap.load(file, saved) {}
    }

    private fun reloadTracks() {
        rideMap.drawTracks(tracks.value.list().map { tracks.value.read(it) })
    }

    private fun showSettings() {
        val items = arrayOf(
            if (largeSpeed) "Speedometer: normal size" else "Speedometer: half screen",
            "Download Northern Territory map",
            "Download Australia map",
            "Import map file",
            "Import GPX",
            "Saved tracks",
            "About",
            getString(R.string.privacy_policy),
        )
        AlertDialog.Builder(this)
            .setTitle(R.string.app_name)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> {
                        largeSpeed = !largeSpeed
                        getSharedPreferences("lean", MODE_PRIVATE).edit().putBoolean("large_speed", largeSpeed).apply()
                        layoutBands()
                    }
                    1 -> download(RegionCatalog.regions[0])
                    2 -> download(RegionCatalog.regions[1])
                    3 -> importMap.launch(arrayOf("*/*"))
                    4 -> importGpx.launch(arrayOf("*/*"))
                    5 -> showTracks()
                    6 -> showAbout()
                    7 -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(getString(R.string.privacy_url))))
                }
            }
            .show()
    }

    private fun showAbout() {
        AlertDialog.Builder(this)
            .setTitle(R.string.app_name_full)
            .setMessage(
                getString(R.string.app_name_full) +
                    "\n\nOffline roads, your location, speed and tracks." +
                    "\n\nMap data © OpenStreetMap contributors. Tiles use the OpenMapTiles schema." +
                    "\n\nPrivacy policy: " + getString(R.string.privacy_url),
            )
            .setPositiveButton(R.string.privacy_policy) { _, _ ->
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(getString(R.string.privacy_url))))
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun download(region: app.organicmaps.custom.region.Region) {
        speed.text = "Downloading ${region.title}…"
        io.execute {
            runCatching { regions.value.download(region) { _, _ -> } }
                .onSuccess { main.post { reloadMap() } }
                .onFailure { main.post { speed.text = "Download failed" } }
        }
    }

    private fun importRegion(uri: Uri) {
        val name = uri.lastPathSegment?.substringAfterLast('/') ?: "imported.mbtiles"
        val destName = if (name.endsWith(".pmtiles") || name.endsWith(".mbtiles")) name else "imported.mbtiles"
        contentResolver.openInputStream(uri)?.use { input ->
            regions.value.destination(destName).outputStream().use { input.copyTo(it) }
        }
        main.post { reloadMap() }
    }

    private fun importTrack(uri: Uri) {
        val xml = contentResolver.openInputStream(uri)?.bufferedReader()?.readText() ?: return
        val track = GpxCodec.read(xml)
        tracks.value.save(track)
        main.post { reloadTracks() }
    }

    private fun showTracks() {
        val files = tracks.value.list()
        if (files.isEmpty()) {
            AlertDialog.Builder(this).setMessage("No saved tracks").setPositiveButton("OK", null).show()
            return
        }
        val labels = files.map { tracks.value.read(it).name + "  " + tracks.value.read(it).color }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Saved tracks")
            .setItems(labels) { _, index -> trackActions(files[index]) }
            .show()
    }

    private fun trackActions(file: java.io.File) {
        val colors = arrayOf("#FFCC00", "#E53935", "#43A047", "#1E88E5", "#8E24AA", "#FB8C00")
        AlertDialog.Builder(this)
            .setItems(arrayOf("Change colour", "Export GPX", "Delete")) { _, which ->
                when (which) {
                    0 -> {
                        val next = colors[(colors.indexOf(tracks.value.read(file).color) + 1).mod(colors.size)]
                        tracks.value.recolor(file, next)
                        reloadTracks()
                    }
                    1 -> {
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "application/gpx+xml"
                            putExtra(Intent.EXTRA_TEXT, file.readText())
                        }
                        startActivity(Intent.createChooser(share, "Export GPX"))
                    }
                    2 -> {
                        tracks.value.delete(file)
                        reloadMap()
                    }
                }
            }
            .show()
    }

    override fun onStart() {
        super.onStart()
        rideMap.onStart()
        RideBus.add(this)
        Choreographer.getInstance().postFrameCallback(frames)
    }

    override fun onResume() {
        super.onResume()
        rideMap.onResume()
    }

    override fun onPause() {
        rideMap.onPause()
        super.onPause()
    }

    override fun onStop() {
        Choreographer.getInstance().removeFrameCallback(frames)
        RideBus.remove(this)
        rideMap.onStop()
        super.onStop()
    }

    override fun onDestroy() {
        rideMap.onDestroy()
        io.shutdown()
        super.onDestroy()
    }

    override fun onLowMemory() {
        super.onLowMemory()
        rideMap.onLowMemory()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        mapView.onSaveInstanceState(outState)
    }
}
