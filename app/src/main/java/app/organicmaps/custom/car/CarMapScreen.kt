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
import android.widget.TextView
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarIcon
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import app.organicmaps.custom.R
import app.organicmaps.custom.map.RideMap
import app.organicmaps.custom.map.ViewIcons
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
    private var dpi = 0
    private var stable = Rect()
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
        fun icon(drawable: Int, click: () -> Unit) = Action.Builder()
            .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, drawable)).build())
            .setOnClickListener(click)
            .build()
        // Keep the host button order Cody already approved.
        val strip = ActionStrip.Builder()
            .addAction(icon(if (RideBus.recording && !RideBus.paused) R.drawable.ic_stop else R.drawable.ic_record) { toggleRecord() })
            .addAction(icon(R.drawable.ic_my_location) { presentation?.rideMap?.recenter() })
            .addAction(icon(ViewIcons.icon(savedViewMode())) { presentation?.cycleViewFromHost() })
            .addAction(icon(R.drawable.ic_settings) { screenManager.push(CarSettingsScreen(carContext) { presentation?.relayout() }) })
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
        val nextDpi = surfaceContainer.dpi
        val sizeChanged = width != surfaceContainer.width || height != surfaceContainer.height || dpi != nextDpi
        surface = surfaceContainer.surface
        width = surfaceContainer.width
        height = surfaceContainer.height
        dpi = nextDpi
        if (presentation == null || sizeChanged) show()
    }

    override fun onVisibleAreaChanged(visibleArea: Rect) {
        // Host strips auto-hide by changing the visible area. Do not resize or recentre the map.
    }

    override fun onStableAreaChanged(stableArea: Rect) {
        val next = Rect(stableArea)
        if (next == stable) return
        stable = next
        presentation?.applyStableArea(stable)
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
        val density = if (dpi > 0) dpi else carContext.resources.displayMetrics.densityDpi
        val manager = carContext.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        display = manager.createVirtualDisplay(
            "lean-car",
            width,
            height,
            density,
            hostSurface,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY,
        )
        val created = CarPresentation(carContext, display!!.display)
        created.show()
        created.onViewChanged = { invalidate() }
        created.layoutFullSurface()
        if (!stable.isEmpty) created.applyStableArea(stable)
        presentation = created
    }

    private fun savedViewMode(): ViewMode {
        val saved = carContext.getSharedPreferences("lean", android.content.Context.MODE_PRIVATE).getString("view_mode", "FOLLOW_3D")
        return runCatching { ViewMode.valueOf(saved!!) }.getOrDefault(ViewMode.FOLLOW_3D)
    }

    private fun toggleRecord() {
        val action = when {
            !RideBus.recording -> RideService.ACTION_START_RECORD
            RideBus.paused -> RideService.ACTION_RESUME_RECORD
            else -> RideService.ACTION_PAUSE_RECORD
        }
        carContext.startService(Intent(carContext, RideService::class.java).setAction(action))
        invalidate()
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

class CarSettingsScreen(
    carContext: CarContext,
    private val onChanged: () -> Unit,
) : Screen(carContext) {
    override fun onGetTemplate(): Template {
        val prefs = carContext.getSharedPreferences("lean", Context.MODE_PRIVATE)
        val limit = carListLimit(carContext)
        val rows = listOf(
            row(if (RideBus.speedoOnly) "Show map" else "Speedometer only") {
                RideBus.speedoOnly = !RideBus.speedoOnly
                prefs.edit().putBoolean("speedo_only", RideBus.speedoOnly).apply()
                onChanged()
                screenManager.pop()
            },
            row("Stop and save recording") {
                carContext.startService(
                    Intent(carContext, RideService::class.java)
                        .setAction(RideService.ACTION_STOP_RECORD)
                        .putExtra(RideService.EXTRA_ASK_NAME, false),
                )
                screenManager.pop()
            },
            row("Go to newest track") {
                startNewestTrack()
                screenManager.pop()
            },
            row("Saved tracks") {
                screenManager.push(CarTracksScreen(carContext))
            },
            row("Speedometer") {
                screenManager.push(CarSpeedometerScreen(carContext, onChanged))
            },
        )
        val list = ItemList.Builder()
        rows.take(limit).forEach { list.addItem(it) }
        return ListTemplate.Builder()
            .setTitle("Settings")
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
    }

    private fun startNewestTrack() {
        val files = TrackStore(carContext).list()
        if (files.isEmpty()) return
        val track = TrackStore(carContext).read(files.first())
        RideBus.guideTrack = track.points
        RideBus.guideToStart = false
        RideBus.guideFollowing = false
    }

    private fun row(title: String, click: () -> Unit): Row =
        Row.Builder().setTitle(title).setOnClickListener(click).build()
}

fun carListLimit(carContext: CarContext): Int {
    val host = runCatching {
        carContext.getCarService(androidx.car.app.constraints.ConstraintManager::class.java)
            .getContentLimit(androidx.car.app.constraints.ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
    }.getOrDefault(6)
    return host.coerceIn(1, 6)
}

class CarSpeedometerScreen(
    carContext: CarContext,
    private val onChanged: () -> Unit,
) : Screen(carContext) {
    override fun onGetTemplate(): Template {
        val prefs = carContext.getSharedPreferences("lean", Context.MODE_PRIVATE)
        val list = ItemList.Builder()
            .addItem(Row.Builder().setTitle(if (prefs.getBoolean("analog_overlay", false)) "Digital speedometer" else "Analog speedometer").setOnClickListener {
                prefs.edit().putBoolean("analog_overlay", !prefs.getBoolean("analog_overlay", false)).apply()
                onChanged()
                screenManager.pop()
            }.build())
            .addItem(Row.Builder().setTitle(if (prefs.getBoolean("large_speed", true)) "Narrower speedometer" else "Wider speedometer").setOnClickListener {
                prefs.edit().putBoolean("large_speed", !prefs.getBoolean("large_speed", true)).apply()
                onChanged()
                screenManager.pop()
            }.build())
            .addItem(Row.Builder().setTitle(if (prefs.getBoolean("speed_on_left", true)) "Speedometer on the right" else "Speedometer on the left").setOnClickListener {
                prefs.edit().putBoolean("speed_on_left", !prefs.getBoolean("speed_on_left", true)).apply()
                onChanged()
                screenManager.pop()
            }.build())
            .build()
        return ListTemplate.Builder()
            .setTitle("Speedometer")
            .setHeaderAction(Action.BACK)
            .setSingleList(list)
            .build()
    }
}

class CarTracksScreen(carContext: CarContext) : Screen(carContext) {
    override fun onGetTemplate(): Template {
        val store = TrackStore(carContext)
        val list = ItemList.Builder()
        val files = store.list().take(carListLimit(carContext))
        if (files.isEmpty()) {
            list.addItem(Row.Builder().setTitle("No saved tracks").build())
        } else {
            files.forEach { file ->
                val track = store.read(file)
                list.addItem(
                    Row.Builder()
                        .setTitle(track.name)
                        .setOnClickListener {
                            RideBus.guideTrack = track.points
                            RideBus.guideToStart = false
                            RideBus.guideFollowing = false
                            screenManager.popToRoot()
                        }
                        .build(),
                )
            }
        }
        return ListTemplate.Builder()
            .setTitle("Saved tracks")
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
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
    private var lastFix: Fix? = null
    private var stable = Rect()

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
        root.addView(mapView)
        root.addView(speed)
        root.addView(gauge)
        root.addView(divider)
        root.addView(guide)
        root.addView(setup)
        root.addView(attribution)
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

    fun layoutFullSurface() {
        if (!::root.isInitialized || root.width == 0) {
            root.post { layoutFullSurface() }
            return
        }
        val prefs = context.getSharedPreferences("lean", Context.MODE_PRIVATE)
        val speedoOnly = RideBus.speedoOnly
        val analog = speedoOnly || prefs.getBoolean("analog_overlay", false)
        val layout = LayoutMath.carSurface(
            root.width,
            root.height,
            prefs.getBoolean("speed_on_left", true),
            prefs.getBoolean("large_speed", true),
            speedoOnly,
            22,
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
        if (!stable.isEmpty) applyStableArea(stable)
    }

    fun relayout() {
        layoutFullSurface()
    }

    fun applyStableArea(area: Rect) {
        stable = Rect(area)
        if (!::root.isInitialized || root.width == 0 || stable.isEmpty) return
        val prefs = context.getSharedPreferences("lean", Context.MODE_PRIVATE)
        val layout = LayoutMath.carSurface(
            root.width,
            root.height,
            prefs.getBoolean("speed_on_left", true),
            prefs.getBoolean("large_speed", true),
            RideBus.speedoOnly,
            22,
        )
        val mapPad = LayoutMath.stablePadding(layout.map, stable.left, stable.top, stable.right, stable.bottom)
        rideMap.setMapPadding(mapPad.left, mapPad.top, mapPad.right, mapPad.bottom)
        val speedPad = LayoutMath.stablePadding(layout.speed, stable.left, stable.top, stable.right, stable.bottom)
        speed.setPadding(speedPad.left, speedPad.top, speedPad.right, speedPad.bottom)
        gauge.setPadding(speedPad.left, speedPad.top, speedPad.right, speedPad.bottom)
    }

    private fun placeBox(view: View, box: app.organicmaps.custom.ride.Box) {
        place(view, box.left, box.top, box.width, box.height)
    }

    fun onFix(fix: Fix) {
        lastFix = fix
        rideMap.onFix(fix)
        if (::speed.isInitialized) speed.text = "${gauge.shownKmh()} km/h"
        if (::gauge.isInitialized) gauge.setSpeedMps(fix.speedMps)
    }

    fun cycleViewFromHost() {
        rideMap.cycleView()
        context.getSharedPreferences("lean", Context.MODE_PRIVATE).edit().putString("view_mode", rideMap.mode.name).apply()
        onViewChanged?.invoke()
    }

    var onViewChanged: (() -> Unit)? = null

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
