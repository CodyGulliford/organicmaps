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
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import app.organicmaps.custom.map.RideMap
import app.organicmaps.custom.map.ViewMode
import app.organicmaps.custom.region.Region
import app.organicmaps.custom.region.RegionCatalog
import app.organicmaps.custom.region.RegionStore
import app.organicmaps.custom.ride.AnalogSpeedView
import app.organicmaps.custom.ride.Fix
import app.organicmaps.custom.ride.LayoutMath
import app.organicmaps.custom.ride.RideBus
import app.organicmaps.custom.ride.RideService
import app.organicmaps.custom.track.GpxCodec
import app.organicmaps.custom.track.TrackGuide
import app.organicmaps.custom.track.TrackStore
import org.maplibre.android.maps.MapView
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity(), RideBus.Listener {
    private lateinit var root: FrameLayout
    private lateinit var mapView: MapView
    private lateinit var rideMap: RideMap
    private lateinit var speed: TextView
    private lateinit var gauge: AnalogSpeedView
    private lateinit var guide: TextView
    private lateinit var attribution: TextView
    private lateinit var buttons: LinearLayout
    private lateinit var recordButton: Button
    private lateinit var viewButton: Button
    private val tracks by lazy { TrackStore(this) }
    private val regions by lazy { RegionStore(this) }
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var largeSpeed = false
    private var analogOverlay = false
    private var insetTop = 0
    private var insetBottom = 0
    private var insetLeft = 0
    private var insetRight = 0
    private var lastFix: Fix? = null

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
            val now = System.currentTimeMillis()
            rideMap.tick(now)
            rideMap.drawLive(RideBus.liveTrack)
            gauge.tick()
            updateGuide()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = prefs()
        largeSpeed = prefs.getBoolean("large_speed", false)
        analogOverlay = prefs.getBoolean("analog_overlay", false)
        RideBus.speedoOnly = prefs.getBoolean("speedo_only", false)
        root = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#101418")) }
        mapView = MapView(this)
        rideMap = RideMap(this, mapView)
        rideMap.setMode(runCatching { ViewMode.valueOf(prefs.getString("view_mode", "FOLLOW_3D")!!) }.getOrDefault(ViewMode.FOLLOW_3D))
        speed = TextView(this).apply {
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#E6101418"))
            gravity = Gravity.CENTER
            text = "— km/h"
        }
        gauge = AnalogSpeedView(this)
        guide = TextView(this).apply {
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#CC101418"))
            textSize = 14f
            gravity = Gravity.CENTER
            visibility = View.GONE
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
        viewButton = addButton(rideMap.modeLabel()) { cycleView() }
        addButton(getString(R.string.recenter)) { rideMap.recenter() }
        addButton("Speedo") { toggleSpeedo() }
        addButton("Track") { chooseTrack() }
        addSettings()

        root.addView(mapView)
        root.addView(speed)
        root.addView(gauge)
        root.addView(guide)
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

        rideMap.start(savedInstanceState)
        reloadMap()
        askLocation()
        if (regions.activeFile() == null && !prefs.getBoolean("map_prompt_skipped", false)) {
            root.post { promptForMap() }
        }
    }

    override fun onFix(fix: Fix) {
        lastFix = fix
        rideMap.onFix(fix)
        val kmh = (fix.speedMps * 3.6f).toInt()
        speed.text = "$kmh km/h"
        speed.textSize = if (largeSpeed) 64f else 28f
        gauge.setSpeedMps(fix.speedMps)
    }

    private fun layoutBands() {
        val width = root.width
        val height = root.height
        if (width == 0 || height == 0) return
        val density = resources.displayMetrics.density
        val speedoOnly = RideBus.speedoOnly
        val bands = if (speedoOnly) {
            LayoutMath.speedoOnly(height, insetTop, insetBottom, (56 * density).toInt())
        } else {
            LayoutMath.bands(
                width, height, insetLeft, insetTop, insetRight, insetBottom, largeSpeed,
                (56 * density).toInt(), (22 * density).toInt(), (64 * density).toInt(),
            )
        }
        val showAnalog = speedoOnly || analogOverlay
        speed.visibility = if (showAnalog) View.GONE else View.VISIBLE
        gauge.visibility = if (showAnalog) View.VISIBLE else View.GONE
        mapView.visibility = if (speedoOnly) View.GONE else View.VISIBLE
        attribution.visibility = if (speedoOnly) View.GONE else View.VISIBLE
        place(speed, insetLeft, bands.speedTop, width - insetLeft - insetRight, bands.speedHeight)
        place(gauge, insetLeft, bands.speedTop, width - insetLeft - insetRight, bands.speedHeight)
        place(mapView, 0, bands.mapTop, width, (bands.mapBottom - bands.mapTop).coerceAtLeast(1))
        place(guide, insetLeft, bands.mapTop, width - insetLeft - insetRight, (28 * density).toInt())
        place(attribution, insetLeft, bands.attributionTop, width - insetLeft - insetRight, (bands.attributionBottom - bands.attributionTop).coerceAtLeast(1))
        place(buttons, insetLeft, bands.buttonsTop, width - insetLeft - insetRight, bands.buttonsBottom - bands.buttonsTop)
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
            textSize = 11f
            setOnClickListener { click() }
        }
        buttons.addView(button, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        return button
    }

    private fun addSettings() {
        val button = ImageButton(this).apply {
            setImageResource(R.drawable.ic_settings)
            setBackgroundColor(Color.TRANSPARENT)
            contentDescription = getString(R.string.settings)
            minimumWidth = (48 * resources.displayMetrics.density).toInt()
            minimumHeight = (48 * resources.displayMetrics.density).toInt()
            setOnClickListener { showSettings() }
        }
        buttons.addView(button, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
    }

    private fun cycleView() {
        rideMap.cycleView()
        viewButton.text = rideMap.modeLabel()
        prefs().edit().putString("view_mode", rideMap.mode.name).apply()
    }

    private fun toggleSpeedo() {
        RideBus.speedoOnly = !RideBus.speedoOnly
        prefs().edit().putBoolean("speedo_only", RideBus.speedoOnly).apply()
        layoutBands()
    }

    private fun promptForMap() {
        AlertDialog.Builder(this)
            .setTitle("Download an offline map")
            .setMessage("No local map is installed. Choose a region, import a file, or skip.")
            .setItems(arrayOf("Northern Territory (70 MB)", "Australia (707 MB)", "Import a map file", "Skip")) { _, which ->
                when (which) {
                    0 -> download(RegionCatalog.regions[0])
                    1 -> download(RegionCatalog.regions[1])
                    2 -> importMap.launch(arrayOf("*/*"))
                    3 -> prefs().edit().putBoolean("map_prompt_skipped", true).apply()
                }
            }
            .show()
    }

    private fun download(region: Region) {
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        val label = TextView(this).apply { text = "Starting ${region.title}…" }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 8)
            addView(label)
            addView(bar)
        }
        val dialog = AlertDialog.Builder(this).setTitle("Downloading").setView(box).setCancelable(false).show()
        io.execute {
            runCatching {
                regions.download(region) { copied, total ->
                    main.post {
                        if (total > 0) {
                            bar.progress = ((copied * 100) / total).toInt()
                            label.text = "${region.title}: ${copied / 1_000_000} / ${total / 1_000_000} MB"
                        } else {
                            label.text = "${region.title}: ${copied / 1_000_000} MB"
                        }
                    }
                }
            }.onSuccess {
                main.post {
                    dialog.dismiss()
                    reloadMap()
                }
            }.onFailure {
                main.post {
                    dialog.dismiss()
                    speed.text = "Download failed"
                }
            }
        }
    }

    private fun chooseTrack() {
        val files = tracks.list()
        if (files.isEmpty()) {
            AlertDialog.Builder(this).setMessage("No saved tracks").setPositiveButton("OK", null).show()
            return
        }
        val labels = files.map { tracks.read(it).name }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Go to track")
            .setItems(labels) { _, index ->
                val track = tracks.read(files[index])
                AlertDialog.Builder(this)
                    .setItems(arrayOf("Nearest point on the track", "Start of the track", "Open start in Google Maps")) { _, choice ->
                        when (choice) {
                            2 -> openGoogleMaps(track.points.first().lat, track.points.first().lon)
                            else -> {
                                RideBus.guideTrack = track.points
                                RideBus.guideToStart = choice == 1
                                RideBus.guideFollowing = false
                                guide.visibility = View.VISIBLE
                            }
                        }
                    }
                    .show()
            }
            .show()
    }

    private fun updateGuide() {
        val fix = lastFix ?: return
        val points = RideBus.guideTrack
        if (points.isEmpty()) {
            guide.visibility = View.GONE
            return
        }
        val state = TrackGuide.guide(points, fix.lat, fix.lon, RideBus.guideToStart, RideBus.guideFollowing) ?: return
        if (!RideBus.guideFollowing && state.onTrack) RideBus.guideFollowing = true
        val text = if (state.warning) {
            "Off track by ${state.offTrackM.toInt()} m · ${state.remainingM.toInt()} m left"
        } else if (RideBus.guideFollowing) {
            "On track · ${state.remainingM.toInt()} m left"
        } else {
            "To track ${state.distanceM.toInt()} m · bearing ${state.bearingDeg.toInt()}°"
        }
        guide.text = text
        guide.visibility = if (RideBus.speedoOnly) View.GONE else View.VISIBLE
        rideMap.drawGuide(fix.lat, fix.lon, state.targetLat, state.targetLon, if (RideBus.guideFollowing) points else emptyList())
    }

    private fun openGoogleMaps(lat: Double, lon: Double) {
        val nav = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$lat,$lon"))
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$lat,$lon"))
        startActivity(if (nav.resolveActivity(packageManager) != null) nav else web)
    }

    private fun askLocation() {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (fine) {
            startRideService()
            return
        }
        val needed = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) needed.add(Manifest.permission.POST_NOTIFICATIONS)
        permission.launch(needed.toTypedArray())
    }

    private fun startRideService() {
        ContextCompat.startForegroundService(this, Intent(this, RideService::class.java))
    }

    private fun toggleRecord() {
        val action = if (RideBus.recording) RideService.ACTION_STOP_RECORD else RideService.ACTION_START_RECORD
        startService(Intent(this, RideService::class.java).setAction(action))
        main.postDelayed({
            recordButton.text = if (RideBus.recording) getString(R.string.stop) else getString(R.string.record)
            reloadTracks()
        }, 300)
    }

    private fun reloadMap() {
        rideMap.load(regions.activeFile(), tracks.list().map { tracks.read(it) }) {}
    }

    private fun reloadTracks() {
        rideMap.drawTracks(tracks.list().map { tracks.read(it) })
    }

    private fun showSettings() {
        val items = arrayOf(
            if (largeSpeed) "Speedometer: normal size" else "Speedometer: half screen",
            if (analogOverlay) "Overlay: digital" else "Overlay: analog",
            if (RideBus.speedoOnly) "Show map" else "Speedo only",
            "Download Northern Territory map",
            "Download Australia map",
            "Import map file",
            "Import GPX",
            "Saved tracks",
            "Go to track",
            "Stop track guidance",
            "About",
            getString(R.string.privacy_policy),
        )
        AlertDialog.Builder(this)
            .setTitle(R.string.app_name)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> {
                        largeSpeed = !largeSpeed
                        prefs().edit().putBoolean("large_speed", largeSpeed).apply()
                        layoutBands()
                    }
                    1 -> {
                        analogOverlay = !analogOverlay
                        prefs().edit().putBoolean("analog_overlay", analogOverlay).apply()
                        layoutBands()
                    }
                    2 -> toggleSpeedo()
                    3 -> download(RegionCatalog.regions[0])
                    4 -> download(RegionCatalog.regions[1])
                    5 -> importMap.launch(arrayOf("*/*"))
                    6 -> importGpx.launch(arrayOf("*/*"))
                    7 -> showTracks()
                    8 -> chooseTrack()
                    9 -> {
                        RideBus.guideTrack = emptyList()
                        RideBus.guideFollowing = false
                        rideMap.clearGuide()
                        guide.visibility = View.GONE
                    }
                    10 -> showAbout()
                    11 -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(getString(R.string.privacy_url))))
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

    private fun importRegion(uri: Uri) {
        val name = uri.lastPathSegment?.substringAfterLast('/') ?: "imported.mbtiles"
        val destName = if (name.endsWith(".pmtiles") || name.endsWith(".mbtiles")) name else "imported.mbtiles"
        contentResolver.openInputStream(uri)?.use { input ->
            regions.destination(destName).outputStream().use { input.copyTo(it) }
        }
        main.post { reloadMap() }
    }

    private fun importTrack(uri: Uri) {
        val xml = contentResolver.openInputStream(uri)?.bufferedReader()?.readText() ?: return
        tracks.save(GpxCodec.read(xml))
        main.post { reloadTracks() }
    }

    private fun showTracks() {
        val files = tracks.list()
        if (files.isEmpty()) {
            AlertDialog.Builder(this).setMessage("No saved tracks").setPositiveButton("OK", null).show()
            return
        }
        val labels = files.map { tracks.read(it).name + "  " + tracks.read(it).color }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Saved tracks").setItems(labels) { _, index -> trackActions(files[index]) }.show()
    }

    private fun trackActions(file: java.io.File) {
        val colors = arrayOf("#FFCC00", "#E53935", "#43A047", "#1E88E5", "#8E24AA", "#FB8C00")
        AlertDialog.Builder(this)
            .setItems(arrayOf("Go to track", "Change colour", "Export GPX", "Delete")) { _, which ->
                when (which) {
                    0 -> {
                        RideBus.guideTrack = tracks.read(file).points
                        RideBus.guideToStart = false
                        RideBus.guideFollowing = false
                    }
                    1 -> {
                        val next = colors[(colors.indexOf(tracks.read(file).color) + 1).mod(colors.size)]
                        tracks.recolor(file, next)
                        reloadTracks()
                    }
                    2 -> {
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "application/gpx+xml"
                            putExtra(Intent.EXTRA_TEXT, file.readText())
                        }
                        startActivity(Intent.createChooser(share, "Export GPX"))
                    }
                    3 -> {
                        tracks.delete(file)
                        reloadMap()
                    }
                }
            }
            .show()
    }

    private fun prefs() = getSharedPreferences("lean", MODE_PRIVATE)

    override fun onStart() {
        super.onStart()
        rideMap.onStart()
        RideBus.add(this)
        Choreographer.getInstance().postFrameCallback(frames)
    }

    override fun onResume() {
        super.onResume()
        rideMap.onResume()
        layoutBands()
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
