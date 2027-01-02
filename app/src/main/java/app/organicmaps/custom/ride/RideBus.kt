package app.organicmaps.custom.ride

import app.organicmaps.custom.track.TrackPoint
import java.util.concurrent.CopyOnWriteArrayList

/** In-process link between the location service, the phone map and Android Auto. */
object RideBus {
    fun interface Listener {
        fun onFix(fix: Fix)
    }

    private val listeners = CopyOnWriteArrayList<Listener>()
    @Volatile var latest: Fix? = null
        private set
    @Volatile var recording: Boolean = false
    @Volatile var paused: Boolean = false
    @Volatile var pendingTrackName: Boolean = false
    @Volatile var followCamera: Boolean = true
    @Volatile var liveTrack: List<TrackPoint> = emptyList()
    @Volatile var guideTrack: List<TrackPoint> = emptyList()
    @Volatile var guideToStart: Boolean = false
    @Volatile var guideFollowing: Boolean = false
    @Volatile var speedoOnly: Boolean = false

    fun add(listener: Listener) {
        listeners.add(listener)
        latest?.let(listener::onFix)
    }

    fun remove(listener: Listener) {
        listeners.remove(listener)
    }

    fun publish(fix: Fix) {
        latest = fix
        listeners.forEach { it.onFix(fix) }
    }
}
