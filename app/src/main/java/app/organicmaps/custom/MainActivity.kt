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
import app.organicmaps.custom.track.TrackEdit
import app.organicmaps.custom.track.TrackEditActivity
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
    private lateinit var divider: View
    private val leftButtons = mutableListOf<ImageButton>()
    private val rightButtons = mutableListOf<ImageButton>()
    private lateinit var recordButton: ImageButton
    private lateinit var viewButton: ImageButton
    private var speedOnLeft = true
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
    private var undoFile: java.io.File? = null
    private var undoTrack: app.organicmaps.custom.track.GpxTrack? = null

    private val permission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        startRideService()
    }
    private val importGpx = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) io.execute { importTrack(uri) }
    }
    private val importMap = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) io.execute { importRegion(uri) }
    }
    private var editingFile: java.io.File? = null
    private var editingMode: String = TrackEditActivity.MODE_TRIM
    private val editTrackPreview = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val file = editingFile ?: return@registerForActivityResult
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val data = result.data ?: return@registerForActivityResult
        val start = data.getIntExtra(TrackEditActivity.EXTRA_START, 0)
        val end = data.getIntExtra(TrackEditActivity.EXTRA_END, 0)
        val track = tracks.read(file)
        undoFile = file
        undoTrack = track
        when (editingMode) {
            TrackEditActivity.MODE_DELETE -> tracks.rewrite(file, track.copy(points = TrackEdit.deleteSection(track.points, start, end)))
            TrackEditActivity.MODE_SPLIT -> {
                val parts = TrackEdit.split(track.points, end)
                tracks.rewrite(file, track.copy(points = parts.first))
                tracks.save(track.copy(name = track.name + " 2", points = parts.second))
            }
            else -> tracks.rewrite(file, track.copy(points = TrackEdit.trim(track.points, start, end)))
        }
        reloadTracks()
    }

    private fun openTrackEditor(file: java.io.File, mode: String) {
        editingFile = file
        editingMode = mode
        editTrackPreview.launch(
            Intent(this, TrackEditActivity::class.java)
                .putExtra(TrackEditActivity.EXTRA_PATH, file.absolutePath)
                .putExtra(TrackEditActivity.EXTRA_MODE, mode),
        )
    }

    private val frames = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            val now = System.currentTimeMillis()
            rideMap.tick(now)
            rideMap.drawLive(RideBus.liveTrack)
            gauge.tick()
            if (!analogOverlay && !RideBus.speedoOnly) speed.text = "${gauge.shownKmh()} km/h"
            updateGuide()
            if (RideBus.pendingTrackName) {
                RideBus.pendingTrackName = false
                promptTrackName()
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = prefs()
        largeSpeed = prefs.getBoolean("large_speed", false)
        analogOverlay = prefs.getBoolean("analog_overlay", false)
        speedOnLeft = prefs.getBoolean("speed_on_left", true)
        RideBus.speedoOnly = prefs.getBoolean("speedo_only", false)
        root = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#101418")) }
        mapView = MapView(this)
        rideMap = RideMap(this, mapView)
        rideMap.setMode(runCatching { ViewMode.valueOf(prefs.getString("view_mode", "FOLLOW_3D")!!) }.getOrDefault(ViewMode.FOLLOW_3D))
        rideMap.onFollowChanged = { following ->
            rideMap.let {
                leftButtons.getOrNull(4)?.alpha = if (following) 1f else 0.45f
                leftButtons.getOrNull(4)?.contentDescription = if (following) "Following location" else "Follow off, tap to recentre"
            }
        }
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
        divider = View(this).apply { setBackgroundColor(Color.parseColor("#FFE53935")) }
        recordButton = iconButton(R.drawable.ic_record, "Record track") { toggleRecord() }
        recordButton.setOnLongClickListener {
            stopRecord(askName = true)
            true
        }
        leftButtons += recordButton
        leftButtons += iconButton(R.drawable.ic_add, "Zoom in") { rideMap.zoomBy(1.0) }
        leftButtons += iconButton(R.drawable.ic_remove, "Zoom out") { rideMap.zoomBy(-1.0) }
        viewButton = iconButton(viewIcon(), "Change view") { cycleView() }
        leftButtons += viewButton
        leftButtons += iconButton(R.drawable.ic_my_location, "Recentre and follow") { rideMap.recenter() }
        rightButtons += iconButton(R.drawable.ic_route, "Saved tracks") { showTracks() }
        rightButtons += iconButton(R.drawable.ic_flag, "Go to track") { chooseTrack() }
        rightButtons += iconButton(R.drawable.ic_speed, "Speedometer only") { toggleSpeedo() }
        rightButtons += iconButton(R.drawable.ic_file_open, "Import map or GPX") { importChoice() }
        rightButtons += iconButton(R.drawable.ic_share, "Export a track") { showTracks() }
        rightButtons += iconButton(R.drawable.ic_settings, getString(R.string.settings)) { showSettings() }

        root.addView(mapView)
        root.addView(speed)
        root.addView(gauge)
        root.addView(divider)
        root.addView(guide)
        root.addView(attribution)
        leftButtons.forEach { root.addView(it) }
        rightButtons.forEach { root.addView(it) }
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
        val layout = LayoutMath.split(
            width, height, insetLeft, insetTop, insetRight, insetBottom,
            speedOnLeft, largeSpeed, speedoOnly,
            (48 * density).toInt(), (8 * density).toInt(),
            leftButtons.size, rightButtons.size, (22 * density).toInt(),
        )
        val showAnalog = speedoOnly || analogOverlay
        speed.visibility = if (showAnalog) View.GONE else View.VISIBLE
        gauge.visibility = if (showAnalog) View.VISIBLE else View.GONE
        mapView.visibility = if (speedoOnly) View.GONE else View.VISIBLE
        attribution.visibility = if (speedoOnly) View.GONE else View.VISIBLE
        divider.visibility = if (speedoOnly) View.GONE else View.VISIBLE
        placeBox(speed, layout.speed)
        placeBox(gauge, layout.speed)
        placeBox(mapView, if (speedoOnly) layout.speed else layout.map)
        place(guide, layout.map.left, layout.map.top, layout.map.width.coerceAtLeast(1), (28 * density).toInt())
        placeBox(attribution, layout.attribution)
        place(divider, layout.dividerX, layout.speed.top, (2 * density).toInt().coerceAtLeast(2), layout.speed.height)
        leftButtons.forEachIndexed { index, button -> placeBox(button, layout.leftButtons[index]) }
        rightButtons.forEachIndexed { index, button -> placeBox(button, layout.rightButtons[index]) }
        rideMap.setMapPadding(0, 0, 0, 0)
    }

    private fun placeBox(view: View, box: app.organicmaps.custom.ride.Box) {
        place(view, box.left, box.top, box.width, box.height)
    }

    private fun place(view: View, left: Int, top: Int, width: Int, height: Int) {
        val params = FrameLayout.LayoutParams(width.coerceAtLeast(1), height.coerceAtLeast(1))
        params.leftMargin = left
        params.topMargin = top
        view.layoutParams = params
    }

    private fun iconButton(icon: Int, description: String, click: () -> Unit): ImageButton {
        return ImageButton(this).apply {
            setImageResource(icon)
            setBackgroundResource(R.drawable.bg_round_button)
            contentDescription = description
            scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
            setPadding(12, 12, 12, 12)
            setOnClickListener { click() }
        }
    }

    private fun viewIcon(): Int = when (rideMap.mode) {
        ViewMode.NORTH -> R.drawable.ic_explore
        ViewMode.HEADING -> R.drawable.ic_navigation
        ViewMode.FOLLOW_3D -> R.drawable.ic_3d_rotation
    }

    private fun cycleView() {
        rideMap.cycleView()
        viewButton.setImageResource(viewIcon())
        prefs().edit().putString("view_mode", rideMap.mode.name).apply()
    }

    private fun importChoice() {
        AlertDialog.Builder(this)
            .setItems(arrayOf("Import map", "Import GPX")) { _, which ->
                if (which == 0) importMap.launch(arrayOf("*/*")) else importGpx.launch(arrayOf("*/*"))
            }
            .show()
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
        val action = when {
            !RideBus.recording -> RideService.ACTION_START_RECORD
            RideBus.paused -> RideService.ACTION_RESUME_RECORD
            else -> RideService.ACTION_PAUSE_RECORD
        }
        startService(Intent(this, RideService::class.java).setAction(action))
        main.postDelayed({ refreshRecordButton() }, 250)
    }

    private fun stopRecord(askName: Boolean) {
        startService(
            Intent(this, RideService::class.java)
                .setAction(RideService.ACTION_STOP_RECORD)
                .putExtra(RideService.EXTRA_ASK_NAME, askName),
        )
        main.postDelayed({
            refreshRecordButton()
            reloadTracks()
        }, 400)
    }

    private fun refreshRecordButton() {
        val recording = RideBus.recording && !RideBus.paused
        recordButton.setImageResource(if (recording) R.drawable.ic_stop else R.drawable.ic_record)
        recordButton.setColorFilter(if (RideBus.recording) Color.parseColor("#E53935") else Color.WHITE)
        recordButton.contentDescription = when {
            !RideBus.recording -> "Record track"
            RideBus.paused -> "Resume recording"
            else -> "Pause recording"
        }
    }

    private fun promptTrackName() {
        val latest = tracks.list().firstOrNull() ?: return
        val input = android.widget.EditText(this).apply { setText(tracks.read(latest).name) }
        AlertDialog.Builder(this)
            .setTitle("Name this ride")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val name = input.text.toString().ifBlank { tracks.read(latest).name }
                tracks.rewrite(latest, tracks.read(latest).copy(name = name))
                reloadTracks()
            }
            .setNegativeButton("Keep", null)
            .show()
    }

    private fun reloadMap() {
        rideMap.load(regions.activeFile(), tracks.list().map { tracks.read(it) }) {}
    }

    private fun reloadTracks() {
        val hidden = prefs().getStringSet("hidden_tracks", emptySet()).orEmpty()
        rideMap.drawTracks(tracks.list().filter { it.name !in hidden }.map { tracks.read(it) })
    }

    private fun showSettings() {
        val items = arrayOf(
            if (largeSpeed) "Speedometer width: normal" else "Speedometer width: half screen",
            if (speedOnLeft) "Speedometer side: right" else "Speedometer side: left",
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
                        speedOnLeft = !speedOnLeft
                        prefs().edit().putBoolean("speed_on_left", speedOnLeft).apply()
                        layoutBands()
                    }
                    2 -> {
                        analogOverlay = !analogOverlay
                        prefs().edit().putBoolean("analog_overlay", analogOverlay).apply()
                        layoutBands()
                    }
                    3 -> toggleSpeedo()
                    4 -> download(RegionCatalog.regions[0])
                    5 -> download(RegionCatalog.regions[1])
                    6 -> importMap.launch(arrayOf("*/*"))
                    7 -> importGpx.launch(arrayOf("*/*"))
                    8 -> showTracks()
                    9 -> chooseTrack()
                    10 -> {
                        RideBus.guideTrack = emptyList()
                        RideBus.guideFollowing = false
                        rideMap.clearGuide()
                        guide.visibility = View.GONE
                    }
                    11 -> showAbout()
                    12 -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(getString(R.string.privacy_url))))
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
        val query = android.widget.EditText(this).apply { hint = "Search tracks" }
        AlertDialog.Builder(this)
            .setTitle("Saved tracks")
            .setView(query)
            .setPositiveButton("Search") { _, _ -> showTrackList(query.text.toString(), "date") }
            .setNeutralButton("Sort") { _, _ ->
                AlertDialog.Builder(this)
                    .setItems(arrayOf("Date", "Name", "Distance")) { _, which ->
                        showTrackList("", listOf("date", "name", "distance")[which])
                    }
                    .show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showTrackList(query: String, sort: String) {
        var files = tracks.list()
        if (query.isNotBlank()) files = files.filter { tracks.read(it).name.contains(query, ignoreCase = true) }
        files = when (sort) {
            "name" -> files.sortedBy { tracks.read(it).name.lowercase() }
            "distance" -> files.sortedByDescending { TrackEdit.stats(tracks.read(it).points).distanceM }
            else -> files.sortedByDescending { it.lastModified() }
        }
        if (files.isEmpty()) {
            AlertDialog.Builder(this).setMessage("No saved tracks").setPositiveButton("OK", null).show()
            return
        }
        val labels = files.map { tracks.read(it).name }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Saved tracks").setItems(labels) { _, index -> trackActions(files[index]) }.show()
    }

    private fun trackActions(file: java.io.File) {
        val colors = arrayOf("#FFCC00", "#E53935", "#43A047", "#1E88E5", "#8E24AA", "#FB8C00")
        AlertDialog.Builder(this)
            .setItems(arrayOf("Go to track", "Rename", "Change colour", "Notes", "Stats", "Trim", "Delete section", "Split", "Merge with next", "Show or hide on map", "Undo last edit", "Export GPX", "Delete")) { _, which ->
                editTrack(file, which, colors)
            }
            .show()
    }

    private fun editTrack(file: java.io.File, which: Int, colors: Array<String>) {
        val track = tracks.read(file)
        fun save(updated: app.organicmaps.custom.track.GpxTrack) {
            undoFile = file
            undoTrack = track
            tracks.rewrite(file, updated)
            reloadTracks()
        }
        when (which) {
            0 -> {
                RideBus.guideTrack = track.points
                RideBus.guideToStart = false
                RideBus.guideFollowing = false
            }
            1 -> {
                val input = android.widget.EditText(this).apply { setText(track.name) }
                AlertDialog.Builder(this).setTitle("Rename").setView(input)
                    .setPositiveButton("Save") { _, _ -> save(track.copy(name = input.text.toString().ifBlank { track.name })) }
                    .show()
            }
            2 -> {
                val next = colors[(colors.indexOf(track.color) + 1).mod(colors.size)]
                save(track.copy(color = next))
            }
            3 -> {
                val input = android.widget.EditText(this).apply { setText(track.notes) }
                AlertDialog.Builder(this).setTitle("Notes").setView(input)
                    .setPositiveButton("Save") { _, _ -> save(track.copy(notes = input.text.toString())) }
                    .show()
            }
            4 -> {
                val stats = TrackEdit.stats(track.points)
                val gain = stats.elevationGainM?.let { "\nElevation gain ${it.toInt()} m" }.orEmpty()
                AlertDialog.Builder(this).setTitle(track.name).setMessage(
                    "Distance ${"%.1f".format(stats.distanceM / 1000.0)} km\n" +
                        "Duration ${stats.durationMs / 60000} min\n" +
                        "Moving ${stats.movingMs / 60000} min\n" +
                        "Average ${"%.0f".format(stats.avgSpeedMps * 3.6)} km/h\n" +
                        "Max ${"%.0f".format(stats.maxSpeedMps * 3.6)} km/h$gain",
                ).setPositiveButton("OK", null).show()
            }
            5 -> openTrackEditor(file, TrackEditActivity.MODE_TRIM)
            6 -> openTrackEditor(file, TrackEditActivity.MODE_DELETE)
            7 -> openTrackEditor(file, TrackEditActivity.MODE_SPLIT)
            8 -> {
                val other = tracks.list().firstOrNull { it != file } ?: return
                save(track.copy(points = TrackEdit.merge(track.points, tracks.read(other).points)))
                tracks.delete(other)
            }
            9 -> {
                val hidden = prefs().getStringSet("hidden_tracks", emptySet()).orEmpty().toMutableSet()
                if (!hidden.add(file.name)) hidden.remove(file.name)
                prefs().edit().putStringSet("hidden_tracks", hidden).apply()
                reloadTracks()
            }
            10 -> {
                val previous = undoTrack
                val target = undoFile
                if (previous != null && target != null) {
                    tracks.rewrite(target, previous)
                    undoTrack = null
                    reloadTracks()
                }
            }
            11 -> {
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "application/gpx+xml"
                    putExtra(Intent.EXTRA_TEXT, GpxCodec.write(track))
                }
                startActivity(Intent.createChooser(share, "Export GPX"))
            }
            12 -> AlertDialog.Builder(this).setMessage("Delete ${track.name}?")
                .setPositiveButton("Delete") { _, _ ->
                    tracks.delete(file)
                    reloadMap()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    private fun askIndex(size: Int, title: String, done: (Int) -> Unit) {
        val input = android.widget.EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            hint = "0 to ${size - 1}"
        }
        AlertDialog.Builder(this).setTitle(title).setView(input)
            .setPositiveButton("OK") { _, _ -> done(input.text.toString().toIntOrNull() ?: 0) }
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
