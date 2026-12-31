package app.organicmaps.custom.car

import android.graphics.Color
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.view.Gravity
import android.view.Surface
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import app.organicmaps.custom.map.RideMap
import app.organicmaps.custom.region.RegionStore
import app.organicmaps.custom.ride.Fix
import app.organicmaps.custom.ride.LayoutMath
import app.organicmaps.custom.ride.RideBus
import app.organicmaps.custom.ride.RideService
import app.organicmaps.custom.track.TrackStore
import android.content.Intent
import android.app.Presentation
import android.content.Context
import android.os.Bundle
import org.maplibre.android.maps.MapView

/**
 * Draws MapLibre into the car host surface at the surface's real pixel size.
 * Controls sit in their own bands inside the visible area.
 */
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
        // Five ride controls are drawn on the surface so they stay visible.
        // The action strip keeps record and recenter reachable if the host covers the surface.
        val strip = ActionStrip.Builder()
            .addAction(Action.Builder().setTitle("Record").setOnClickListener { toggleRecord() }.build())
            .addAction(Action.Builder().setTitle("Centre").setOnClickListener { presentation?.rideMap?.recenter() }.build())
            .build()
        return NavigationTemplate.Builder()
            .setActionStrip(strip)
            .setMapActionStrip(ActionStrip.Builder().addAction(Action.PAN).build())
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
        presentation?.rideMap?.onFix(fix)
        presentation?.setSpeed(fix.speedMps)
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
    private lateinit var attribution: TextView
    private lateinit var buttons: LinearLayout
    private var area = Rect()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = FrameLayout(context).apply { setBackgroundColor(Color.parseColor("#101418")) }
        mapView = MapView(context)
        rideMap = RideMap(context, mapView)
        speed = TextView(context).apply {
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#E6101418"))
            gravity = Gravity.CENTER
            textSize = 36f
            text = "— km/h"
        }
        attribution = TextView(context).apply {
            text = "© OpenStreetMap contributors © OpenMapTiles"
            setBackgroundColor(Color.WHITE)
            setTextColor(Color.BLACK)
            textSize = 11f
            gravity = Gravity.CENTER_VERTICAL
        }
        buttons = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#F2101418"))
        }
        add("Record") { toggle() }
        add("+") { rideMap.zoomBy(1.0) }
        add("−") { rideMap.zoomBy(-1.0) }
        add("View") { rideMap.cycleView() }
        add("Centre") { rideMap.recenter() }
        root.addView(mapView)
        root.addView(speed)
        root.addView(attribution)
        root.addView(buttons)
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
        val bands = LayoutMath.bands(
            width = root.width,
            height = root.height,
            insetLeft = area.left,
            insetTop = area.top,
            insetRight = root.width - area.right,
            insetBottom = root.height - area.bottom,
            largeSpeedometer = context.getSharedPreferences("lean", Context.MODE_PRIVATE).getBoolean("large_speed", true),
            buttonHeight = 64,
            attributionHeight = 22,
            compactSpeedHeight = 72,
        )
        place(speed, area.left, bands.speedTop, area.width(), bands.speedHeight)
        place(mapView, area.left, bands.mapTop, area.width(), bands.mapHeight)
        place(attribution, area.left, bands.attributionTop, area.width(), bands.attributionBottom - bands.attributionTop)
        place(buttons, area.left, bands.buttonsTop, area.width(), bands.buttonsBottom - bands.buttonsTop)
    }

    fun setSpeed(speedMps: Float) {
        if (::speed.isInitialized) speed.text = "${(speedMps * 3.6f).toInt()} km/h"
    }

    private fun toggle() {
        val action = if (RideBus.recording) RideService.ACTION_STOP_RECORD else RideService.ACTION_START_RECORD
        context.startService(Intent(context, RideService::class.java).setAction(action))
    }

    private fun add(label: String, click: () -> Unit) {
        val button = android.widget.Button(context).apply {
            text = label
            isAllCaps = false
            setOnClickListener { click() }
        }
        buttons.addView(button, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
    }

    private fun place(view: android.view.View, left: Int, top: Int, width: Int, height: Int) {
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
