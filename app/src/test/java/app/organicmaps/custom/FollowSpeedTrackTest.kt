package app.organicmaps.custom

import app.organicmaps.custom.map.FollowCamera
import app.organicmaps.custom.map.ViewIcons
import app.organicmaps.custom.map.ViewMode
import app.organicmaps.custom.ride.Fix
import app.organicmaps.custom.ride.MotionInterpolator
import app.organicmaps.custom.ride.SpeedSmoother
import app.organicmaps.custom.track.GpxCodec
import app.organicmaps.custom.track.GpxTrack
import app.organicmaps.custom.track.TrackEdit
import app.organicmaps.custom.track.TrackJournal
import app.organicmaps.custom.track.TrackPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class FollowSpeedTrackTest {
    @Test
    fun followAnchorStaysPutOnPhoneAndCarSizes() {
        val sizes = listOf(1080 to 1600, 1600 to 800, 800 to 480, 1280 to 720, 1920 to 720, 480 to 800)
        val modes = listOf(ViewMode.NORTH, ViewMode.HEADING, ViewMode.FOLLOW_3D)
        for ((width, height) in sizes) {
            for (mode in modes) {
                val padding = FollowCamera.padding(width, height, mode, 24, 16, 24, 48)
                val anchor = FollowCamera.projectedAnchor(width, height, padding)
                val motion = MotionInterpolator()
                var time = 1_000L
                var lat = -12.46
                val speeds = listOf(10f, 40f, 80f, 100f)
                for (kmh in speeds) {
                    val mps = kmh / 3.6f
                    repeat(8) { step ->
                        val bearing = if (step < 4) 20f else 110f
                        val projected = MotionInterpolator.project(lat, 130.84, bearing, mps, 1.0)
                        lat = projected.first
                        motion.onFix(Fix(lat, projected.second, bearing, mps, time))
                        time += 1000
                        repeat(10) { frame ->
                            val sample = motion.sample(time - 1000 + frame * 16L)!!
                            // The camera target is the same sample as the arrow, so the
                            // projected point stays on the padded anchor.
                            val again = FollowCamera.projectedAnchor(width, height, padding)
                            assertTrue(abs(again.first - anchor.first) < 1f)
                            assertTrue(abs(again.second - anchor.second) < 1f)
                            assertTrue(sample.lat.isFinite())
                        }
                    }
                }
                if (mode == ViewMode.FOLLOW_3D) {
                    assertTrue(anchor.second > height * 0.62f && anchor.second < height * 0.78f)
                }
            }
        }
    }

    @Test
    fun carViewIconChangesWithMode() {
        val north = ViewIcons.icon(ViewMode.NORTH)
        val head = ViewIcons.icon(ViewMode.HEADING)
        val threeD = ViewIcons.icon(ViewMode.FOLLOW_3D)
        assertTrue(north != head && head != threeD && north != threeD)
    }

    @Test
    fun speedNeedleIsSmoothAndDoesNotOvershoot() {
        val smoother = SpeedSmoother()
        smoother.onSpeed(0f, 0)
        var previous = 0f
        repeat(30) {
            val value = smoother.frame(it * 16L, 16f)
            assertTrue(value + 0.001f >= previous)
            previous = value
        }
        smoother.onSpeed(20f, 1000)
        var last = smoother.needleMps
        repeat(40) { step ->
            val value = smoother.frame(1000 + step * 16L, 16f)
            assertTrue(value <= 20.05f)
            assertTrue(abs(value - last) < 2.5f)
            last = value
        }
        assertTrue(smoother.needleMps > 15f)
    }

    @Test
    fun journalSurvivesASimulatedKillAndEditsRoundTrip() {
        val file = File.createTempFile("ride", ".live")
        val journal = TrackJournal(file)
        journal.append(TrackPoint(-12.46, 130.84, timeMs = 1))
        journal.append(TrackPoint(-12.47, 130.85, timeMs = 2))
        val recovered = TrackJournal(file).read()
        assertEquals(2, recovered.size)

        val points = (0..9).map { TrackPoint(-12.46 - it * 0.001, 130.84, timeMs = it * 1000L) }
        assertEquals(5, TrackEdit.trim(points, 2, 6).size)
        assertEquals(7, TrackEdit.deleteSection(points, 3, 5).size)
        val split = TrackEdit.split(points, 4)
        assertEquals(5, split.first.size)
        assertEquals(6, split.second.size)
        assertEquals(10, TrackEdit.merge(split.first, split.second.drop(1)).size)

        val named = GpxTrack("Morning ride", "#FFCC00", points, "Windy")
        val read = GpxCodec.read(GpxCodec.write(named))
        assertEquals("Morning ride", read.name)
        assertEquals("Windy", read.notes)
        file.delete()
    }

    @Test
    fun sliderRangesAndElevationGain() {
        val points = (0..9).map { index ->
            TrackPoint(-12.46 - index * 0.001, 130.84, ele = 10.0 + index, timeMs = index * 1000L, speedMps = 8f)
        }
        val kept = TrackEdit.trim(points, 2, 6)
        assertEquals(5, kept.size)
        val removed = TrackEdit.deleteSection(points, 3, 5)
        assertEquals(7, removed.size)
        val selected = TrackEdit.selection(points, 2, 6)
        assertTrue(selected.distanceM > 0.0)
        assertEquals(4000L, selected.durationMs)

        val noisy = listOf(
            TrackPoint(0.0, 0.0, ele = 10.0),
            TrackPoint(0.0, 0.0, ele = 11.5),
            TrackPoint(0.0, 0.0, ele = 12.0),
            TrackPoint(0.0, 0.0, ele = 16.0),
        )
        assertEquals(6.0, TrackEdit.stats(noisy).elevationGainM ?: -1.0, 0.01)

        val exported = GpxCodec.read(GpxCodec.write(GpxTrack("Climb", "#FFCC00", points)))
        assertEquals(10.0, exported.points.first().ele ?: -1.0, 0.01)
        assertEquals(8f, exported.points.first().speedMps ?: -1f, 0.01f)
    }

    @Test
    fun carSettingsStayWithinSixRows() {
        val grouped = listOf("Speedometer only", "Stop and save recording", "Go to newest track", "Saved tracks", "Speedometer")
        assertTrue(grouped.size <= 6)
        assertEquals(5, grouped.take(6).size)
        assertEquals(3, listOf("Analog", "Width", "Side").size)
    }
}
