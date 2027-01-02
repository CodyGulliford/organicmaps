package app.organicmaps.custom.ride

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.organicmaps.custom.R
import app.organicmaps.custom.track.GpxTrack
import app.organicmaps.custom.track.TrackJournal
import app.organicmaps.custom.track.TrackRecorder
import app.organicmaps.custom.track.TrackStore
import java.util.concurrent.Executors

/**
 * Foreground location service. Recording uses this service so the app does not
 * request ACCESS_BACKGROUND_LOCATION. Track files are written off the main thread.
 */
class RideService : Service(), LocationListener {
    private val recorder = TrackRecorder()
    private val writer = Executors.newSingleThreadExecutor()
    private lateinit var locations: LocationManager

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        locations = getSystemService(LocationManager::class.java)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_RECORD -> stopRecording(intent.getBooleanExtra(EXTRA_ASK_NAME, false))
            ACTION_START_RECORD -> startRecording()
            ACTION_PAUSE_RECORD -> pauseRecording()
            ACTION_RESUME_RECORD -> resumeRecording()
        }
        recoverJournal()
        startInForeground()
        startLocation()
        return START_STICKY
    }

    override fun onDestroy() {
        locations.removeUpdates(this)
        writer.shutdown()
        super.onDestroy()
    }

    override fun onLocationChanged(location: Location) {
        val fix = Fix(
            lat = location.latitude,
            lon = location.longitude,
            bearingDeg = if (location.hasBearing()) location.bearing else RideBus.latest?.bearingDeg ?: 0f,
            speedMps = if (location.hasSpeed()) location.speed else 0f,
            timeMs = System.currentTimeMillis(),
            ele = if (location.hasAltitude()) location.altitude else null,
            fixTimeMs = if (location.time > 0L) location.time else System.currentTimeMillis(),
        )
        RideBus.publish(fix)
        if (recorder.onFix(fix)) {
            RideBus.liveTrack = recorder.snapshot()
            val point = RideBus.liveTrack.last()
            writer.execute { TrackJournal(TrackStore(this).journalFile()).append(point) }
        }
    }

    private fun startLocation() {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!fine) return
        val provider = when {
            locations.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            else -> LocationManager.NETWORK_PROVIDER
        }
        // Ask for fixes as fast as the provider allows. Speed comes from the Doppler fix.
        locations.requestLocationUpdates(LocationManager.GPS_PROVIDER, 0L, 0f, this, Looper.getMainLooper())
        if (provider != LocationManager.GPS_PROVIDER) {
            locations.requestLocationUpdates(provider, 0L, 0f, this, Looper.getMainLooper())
        }
    }

    private fun startRecording() {
        recorder.start()
        RideBus.recording = true
        RideBus.paused = false
        RideBus.liveTrack = emptyList()
        writer.execute { TrackJournal(TrackStore(this).journalFile()).clear() }
        startInForeground()
    }

    private fun pauseRecording() {
        recorder.pause()
        RideBus.paused = true
        startInForeground()
    }

    private fun resumeRecording() {
        recorder.resume()
        RideBus.paused = false
        startInForeground()
    }

    private fun recoverJournal() {
        if (recorder.recording) return
        val journal = TrackJournal(TrackStore(this).journalFile())
        if (!journal.exists()) return
        val points = journal.read()
        recorder.start(points)
        RideBus.recording = true
        RideBus.liveTrack = points
    }

    private fun stopRecording(askName: Boolean) {
        val points = recorder.stop()
        RideBus.recording = false
        RideBus.paused = false
        RideBus.liveTrack = emptyList()
        if (points.size >= 2) {
            writer.execute {
                val store = TrackStore(this)
                store.save(GpxTrack(defaultName(), "#FFCC00", points))
                TrackJournal(store.journalFile()).clear()
                RideBus.pendingTrackName = askName
            }
        } else {
            TrackJournal(TrackStore(this).journalFile()).clear()
        }
        startInForeground()
    }

    private fun defaultName(): String {
        val stamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date())
        return "Ride $stamp"
    }

    private fun startInForeground() {
        val notification = notification()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(42, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(42, notification)
        }
    }

    private fun notification(): Notification {
        val text = if (RideBus.recording) getString(R.string.recording_notification) else "Showing your location"
        return NotificationCompat.Builder(this, CHANNEL)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true)
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.recording_channel), NotificationManager.IMPORTANCE_LOW),
        )
    }

    companion object {
        const val ACTION_START_RECORD = "app.organicmaps.custom.START_RECORD"
        const val ACTION_STOP_RECORD = "app.organicmaps.custom.STOP_RECORD"
        const val ACTION_PAUSE_RECORD = "app.organicmaps.custom.PAUSE_RECORD"
        const val ACTION_RESUME_RECORD = "app.organicmaps.custom.RESUME_RECORD"
        const val EXTRA_ASK_NAME = "ask_name"
        private const val CHANNEL = "ride"
    }
}
