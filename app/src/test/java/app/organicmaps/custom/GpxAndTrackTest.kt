package app.organicmaps.custom

import app.organicmaps.custom.ride.Fix
import app.organicmaps.custom.ride.MotionInterpolator
import app.organicmaps.custom.track.GpxCodec
import app.organicmaps.custom.track.GpxTrack
import app.organicmaps.custom.track.TrackPoint
import app.organicmaps.custom.track.TrackRecorder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GpxAndTrackTest {
    @Test
    fun gpxRoundTripKeepsPointsAndColour() {
        val track = GpxTrack(
            name = "Darwin ride",
            color = "#E53935",
            points = listOf(
                TrackPoint(-12.4634, 130.8456, timeMs = 1_700_000_000_000),
                TrackPoint(-12.4640, 130.8460, timeMs = 1_700_000_001_000),
            ),
        )
        val read = GpxCodec.read(GpxCodec.write(track))
        assertEquals(track.name, read.name)
        assertEquals(track.color, read.color)
        assertEquals(2, read.points.size)
        assertEquals(track.points[0].lat, read.points[0].lat, 0.0000001)
        assertEquals(track.points[1].lon, read.points[1].lon, 0.0000001)
    }

    @Test
    fun recorderKeepsMovedPointsAndInterpolates() {
        val recorder = TrackRecorder(minDistanceM = 4.0, minIntervalMs = 1000)
        recorder.start()
        val start = Fix(-12.46, 130.84, 10f, 12f, 1_000)
        val near = Fix(-12.46001, 130.84, 12f, 12f, 1_200)
        val far = Fix(-12.461, 130.84, 20f, 14f, 2_500)
        assertTrue(recorder.onFix(start))
        assertTrue(!recorder.onFix(near))
        assertTrue(recorder.onFix(far))
        assertEquals(2, recorder.stop().size)

        val motion = MotionInterpolator()
        motion.onFix(start)
        motion.onFix(far)
        val mid = motion.sample(1_750)!!
        assertTrue(mid.lat < start.lat && mid.lat > far.lat)
    }
}
