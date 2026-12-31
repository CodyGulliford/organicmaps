package app.organicmaps.custom.car

import android.app.Presentation
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Bundle
import android.view.Gravity
import android.view.Surface
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import app.organicmaps.custom.R
import app.organicmaps.custom.map.RideMap
import app.organicmaps.custom.map.ViewMode
import app.organicmaps.custom.region.RegionStore
import app.organicmaps.custom.ride.AnalogSpeedView
import app.organicmaps.custom.ride.Fix
import app.organicmaps.custom.ride.LayoutMath
import app.organicmaps.custom.ride.RideBus
import app.organicmaps.custom.ride.RideService
import app.organicmaps.custom.track.TrackGuide
import app.organicmaps.custom.track.TrackStore
import org.maplibre.android.maps.MapView

class CarMapScreen(carContext: CarContext) : Screen(carContext), SurfaceCallback, RideBus.Listener {
    private var surface: Surface? = null
    private var width = 0
    private var height = 0
    private var visible = Rect()
    private var display: VirtualDisplay? = null
    private var presentation: CarPresentation? = null

    init {
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(this)
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                release()
            }
        })
        RideBus.add(this)
    }

    override fun onGetTemplate(): Template {
        val settings = Action.Builder()
            .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_settings)).build())
            .setOnClickListener { presentation?.cycleSettings() }
            .build()
        fun icon(drawable: Int, click: () -> Unit) = Action.Builder()
            .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, drawable)).build())
            .setOnClickListener(click)
            .build()
        val strip = ActionStrip.Builder()
            .addAction(icon(R.drawable.ic_record) { toggleRecord() })
            .addAction(icon(R.drawable.ic_my_location) { presentation?.rideMap?.recenter() })
            .addAction(icon(R.drawable.ic_explore) { presentation?.cycleViewFromHost() })
            .addAction(settings)
            .build()
        return NavigationTemplate.Builder()
            .setActionStrip(strip)
            .setMapActionStrip(
                ActionStrip.Builder()
                    .addAction(Action.PAN)
                    .addAction(icon(R.drawable.ic_add) { presentation?.rideMap?.zoomBy(1.0) })
                    .addAction(icon(R.drawable.ic_remove) { presentation?.rideMap?.zoomBy(-1.0) })
                    .build(),
            )
            .build()
    }

    override fun onSurfaceAvailable(surfaceContainer: SurfaceContainer) {
        surface = surfaceContainer.surface
        width = surfaceContainer.width
        height = surfaceContainer.height
        show()
    }

    override fun onVisibleAreaChanged(visibleArea: Rect) {
        visible = Rect(visibleArea)
        presentation?.layout(visible)
    }

    override fun onStableAreaChanged(stableArea: Rect) {
        if (visible.isEmpty) {
            visible = Rect(stableArea)
            presentation?.layout(visible)
        }
    }

    override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) {
        release()
    }

    override fun onFix(fix: Fix) {
        presentation?.onFix(fix)
    }

    private fun show() {
        val hostSurface = surface ?: return
        if (width <= 0 || height <= 0) return
        releaseDisplayOnly()
        val manager = carContext.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        display = manager.createVirtualDisplay(
            "lean-car",
            width,
            height,
            carContext.resources.displayMetrics.densityDpi,
            hostSurface,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY,
        )
        val created = CarPresentation(carContext, display!!.display)
        created.show()
        created.layout(if (visible.isEmpty) Rect(0, 0, width, height) else visible)
        presentation = created
    }

    private fun toggleRecord() {
        val action = if (RideBus.recording) RideService.ACTION_STOP_RECORD else RideService.ACTION_START_RECORD
        carContext.startService(Intent(carContext, RideService::class.java).setAction(action))
    }

    private fun releaseDisplayOnly() {
        presentation?.dismiss()
        presentation = null
        display?.release()
        display = null
    }

    private fun release() {
        RideBus.remove(this)
        releaseDisplayOnly()
        surface = null
    }
}

private class CarPresentation(
    context: Context,
    display: android.view.Display,
) : Presentation(context, display) {
    lateinit var rideMap: RideMap
        private set
    private lateinit var root: FrameLayout
    private lateinit var mapView: MapView
    private lateinit var speed: TextView
    private lateinit var gauge: AnalogSpeedView
    private lateinit var guide: TextView
    private lateinit var setup: TextView
    private lateinit var attribution: TextView
    private lateinit var divider: View
    private val leftButtons = mutableListOf<ImageButton>()
    private val rightButtons = mutableListOf<ImageButton>()
    private lateinit var recordButton: ImageButton
    private lateinit var viewButton: ImageButton
    private var area = Rect()
    private var lastFix: Fix? = null
    private var settingsStep = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = context.getSharedPreferences("lean", Context.MODE_PRIVATE)
        root = FrameLayout(context).apply { setBackgroundColor(Color.parseColor("#101418")) }
        mapView = MapView(context)
        rideMap = RideMap(context, mapView)
        rideMap.setMode(runCatching { ViewMode.valueOf(prefs.getString("view_mode", "FOLLOW_3D")!!) }.getOrDefault(ViewMode.FOLLOW_3D))
        speed = TextView(context).apply {
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#E6101418"))
            gravity = Gravity.CENTER
            textSize = 36f
            text = "— km/h"
        }
        gauge = AnalogSpeedView(context)
        guide = TextView(context).apply {
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#CC101418"))
            gravity = Gravity.CENTER
            textSize = 16f
        }
        setup = TextView(context).apply {
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#E6101418"))
            gravity = Gravity.CENTER
            textSize = 20f
            text = "No offline map. On the phone, download Northern Territory or Australia, or import a map file."
            visibility = if (RegionStore(context).activeFile() == null) View.VISIBLE else View.GONE
        }
        attribution = TextView(context).apply {
            text = "© OpenStreetMap contributors © OpenMapTiles"
            setBackgroundColor(Color.WHITE)
            setTextColor(Color.BLACK)
            textSize = 11f
            gravity = Gravity.CENTER_VERTICAL
        }
        divider = View(context).apply { setBackgroundColor(Color.parseColor("#FFE53935")) }
        recordButton = icon(R.drawable.ic_record, "Record track") { toggle() }
        leftButtons += recordButton
        leftButtons += icon(R.drawable.ic_add, "Zoom in") { rideMap.zoomBy(1.0) }
        leftButtons += icon(R.drawable.ic_remove, "Zoom out") { rideMap.zoomBy(-1.0) }
        viewButton = icon(viewIcon(), "Change view") { cycleView() }
        leftButtons += viewButton
        leftButtons += icon(R.drawable.ic_my_location, "Recentre and follow") { rideMap.recenter() }
        rightButtons += icon(R.drawable.ic_flag, "Go to track") { startFirstTrack() }
        rightButtons += icon(R.drawable.ic_speed, "Speedometer only") { toggleSpeedo() }
        rightButtons += icon(R.drawable.ic_settings, "Settings") { cycleSettings() }
        root.addView(mapView)
        root.addView(speed)
        root.addView(gauge)
        root.addView(divider)
        root.addView(guide)
        root.addView(setup)
        root.addView(attribution)
        leftButtons.forEach { root.addView(it) }
        rightButtons.forEach { root.addView(it) }
        setContentView(root)
        rideMap.start(null)
        rideMap.onStart()
        rideMap.onResume()
        val tracks = TrackStore(context).list().map { TrackStore(context).read(it) }
        rideMap.load(RegionStore(context).activeFile(), tracks) {}
        root.post(object : Runnable {
            override fun run() {
                rideMap.tick(System.currentTimeMillis())
                rideMap.drawLive(RideBus.liveTrack)
                gauge.tick()
                updateGuide()
                setup.visibility = if (RegionStore(context).activeFile() == null) View.VISIBLE else View.GONE
                root.postOnAnimation(this)
            }
        })
    }

    fun layout(visible: Rect) {
        area = Rect(visible)
        if (!::root.isInitialized || root.width == 0) {
            root.post { layout(visible) }
            return
        }
        val prefs = context.getSharedPreferences("lean", Context.MODE_PRIVATE)
        val speedoOnly = RideBus.speedoOnly
        val analog = speedoOnly || prefs.getBoolean("analog_overlay", false)
        val layout = LayoutMath.split(
            root.width, root.height, area.left, area.top, root.width - area.right, root.height - area.bottom,
            prefs.getBoolean("speed_on_left", true), prefs.getBoolean("large_speed", true), speedoOnly,
            56, 8, leftButtons.size, rightButtons.size, 22,
        )
        speed.visibility = if (analog) View.GONE else View.VISIBLE
        gauge.visibility = if (analog) View.VISIBLE else View.GONE
        mapView.visibility = if (speedoOnly) View.GONE else View.VISIBLE
        attribution.visibility = if (speedoOnly) View.GONE else View.VISIBLE
        divider.visibility = if (speedoOnly) View.GONE else View.VISIBLE
        placeBox(speed, layout.speed)
        placeBox(gauge, layout.speed)
        placeBox(mapView, if (speedoOnly) layout.speed else layout.map)
        place(guide, layout.map.left, layout.map.top, layout.map.width.coerceAtLeast(1), 28)
        place(setup, layout.map.left, layout.map.top + 32, layout.map.width.coerceAtLeast(1), 72)
        placeBox(attribution, layout.attribution)
        place(divider, layout.dividerX, layout.speed.top, 3, layout.speed.height)
        leftButtons.forEachIndexed { index, button -> placeBox(button, layout.leftButtons[index]) }
        rightButtons.forEachIndexed { index, button -> placeBox(button, layout.rightButtons[index]) }
        rideMap.setMapPadding(0, 0, 0, 0)
    }

    private fun placeBox(view: View, box: app.organicmaps.custom.ride.Box) {
        place(view, box.left, box.top, box.width, box.height)
    }

    fun onFix(fix: Fix) {
        lastFix = fix
        rideMap.onFix(fix)
        if (::speed.isInitialized) speed.text = "${(fix.speedMps * 3.6f).toInt()} km/h"
        if (::gauge.isInitialized) gauge.setSpeedMps(fix.speedMps)
    }

    fun cycleSettings() {
        val prefs = context.getSharedPreferences("lean", Context.MODE_PRIVATE)
        settingsStep = (settingsStep + 1) % 3
        when (settingsStep) {
            1 -> prefs.edit().putBoolean("analog_overlay", !prefs.getBoolean("analog_overlay", false)).apply()
            2 -> prefs.edit().putBoolean("large_speed", !prefs.getBoolean("large_speed", true)).apply()
            else -> toggleSpeedo()
        }
        layout(area)
        guide.text = when (settingsStep) {
            1 -> "Speedometer style changed"
            2 -> "Speedometer size changed"
            else -> "Map or speedo-only changed"
        }
        guide.visibility = View.VISIBLE
    }

    fun cycleViewFromHost() {
        cycleView()
    }

    private fun cycleView() {
        rideMap.cycleView()
        viewButton.setImageResource(viewIcon())
        context.getSharedPreferences("lean", Context.MODE_PRIVATE).edit().putString("view_mode", rideMap.mode.name).apply()
    }

    private fun viewIcon(): Int = when (rideMap.mode) {
        ViewMode.NORTH -> R.drawable.ic_explore
        ViewMode.HEADING -> R.drawable.ic_navigation
        ViewMode.FOLLOW_3D -> R.drawable.ic_3d_rotation
    }

    private fun icon(drawable: Int, description: String, click: () -> Unit): ImageButton {
        return ImageButton(context).apply {
            setImageResource(drawable)
            setBackgroundResource(R.drawable.bg_round_button)
            contentDescription = description
            scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
            setOnClickListener { click() }
        }
    }

    private fun toggleSpeedo() {
        RideBus.speedoOnly = !RideBus.speedoOnly
        context.getSharedPreferences("lean", Context.MODE_PRIVATE).edit().putBoolean("speedo_only", RideBus.speedoOnly).apply()
        layout(area)
    }

    private fun startFirstTrack() {
        val files = TrackStore(context).list()
        if (files.isEmpty()) {
            guide.text = "No saved tracks"
            guide.visibility = View.VISIBLE
            return
        }
        val track = TrackStore(context).read(files.first())
        RideBus.guideTrack = track.points
        RideBus.guideToStart = false
        RideBus.guideFollowing = false
        guide.visibility = View.VISIBLE
    }

    private fun updateGuide() {
        val fix = lastFix ?: return
        val points = RideBus.guideTrack
        if (points.isEmpty()) return
        val state = TrackGuide.guide(points, fix.lat, fix.lon, RideBus.guideToStart, RideBus.guideFollowing) ?: return
        if (!RideBus.guideFollowing && state.onTrack) RideBus.guideFollowing = true
        guide.text = if (state.warning) {
            "Off track ${state.offTrackM.toInt()} m · ${state.remainingM.toInt()} m left"
        } else if (RideBus.guideFollowing) {
            "On track · ${state.remainingM.toInt()} m left"
        } else {
            "To track ${state.distanceM.toInt()} m · ${state.bearingDeg.toInt()}°"
        }
        guide.visibility = View.VISIBLE
        rideMap.drawGuide(fix.lat, fix.lon, state.targetLat, state.targetLon, if (RideBus.guideFollowing) points else emptyList())
    }

    private fun toggle() {
        val action = if (RideBus.recording) RideService.ACTION_STOP_RECORD else RideService.ACTION_START_RECORD
        context.startService(Intent(context, RideService::class.java).setAction(action))
    }

    private fun place(view: View, left: Int, top: Int, width: Int, height: Int) {
        val params = FrameLayout.LayoutParams(width.coerceAtLeast(1), height.coerceAtLeast(1))
        params.leftMargin = left
        params.topMargin = top
        view.layoutParams = params
    }

    override fun dismiss() {
        if (::rideMap.isInitialized) {
            rideMap.onPause()
            rideMap.onStop()
            rideMap.onDestroy()
        }
        super.dismiss()
    }
}
