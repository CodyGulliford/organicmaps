package app.organicmaps.custom

import app.organicmaps.custom.ride.Fix
import app.organicmaps.custom.ride.LayoutMath
import app.organicmaps.custom.ride.MotionInterpolator
import app.organicmaps.custom.track.TrackGuide
import app.organicmaps.custom.track.TrackPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class GuideAndMotionTest {
    @Test
    fun interpolationDoesNotSnapBackWhenAFixArrivesEarly() {
        val motion = MotionInterpolator()
        motion.onFix(Fix(-12.4600, 130.8400, 0f, 10f, 1_000))
        motion.onFix(Fix(-12.4590, 130.8400, 0f, 10f, 2_000))
        val mid = motion.sample(1_500)!!
        motion.onFix(Fix(-12.4580, 130.8400, 0f, 10f, 1_800))
        val after = motion.sample(1_800)!!
        assertTrue(abs(after.lat - mid.lat) < 0.0002)
        val later = motion.sample(2_200)!!
        assertTrue(later.lat > after.lat)
    }

    @Test
    fun bearingTakesTheShortPathAcrossNorth() {
        val turned = MotionInterpolator.lerpAngle(350f, 10f, 0.5f)
        assertTrue(turned < 5f || turned > 355f)
    }

    @Test
    fun nearestPointFallsOnTheTrackSegment() {
        val track = listOf(
            TrackPoint(-12.4600, 130.8400),
            TrackPoint(-12.4600, 130.8500),
        )
        val hit = TrackGuide.nearest(track, -12.4604, 130.8450)!!
        assertEquals(-12.4600, hit.lat, 0.0002)
        assertEquals(130.8450, hit.lon, 0.0003)
        assertTrue(hit.offTrackM in 30.0..60.0)
        val guide = TrackGuide.guide(track, -12.4600, 130.8400, toStart = true, following = false)!!
        assertTrue(guide.distanceM < 5.0)
    }

    @Test
    fun speedoOnlyAndButtonsStayApart() {
        val sizes = listOf(intArrayOf(1080, 2400, 80, 60), intArrayOf(800, 480, 0, 0), intArrayOf(1920, 720, 0, 0))
        for (size in sizes) {
            val bands = LayoutMath.speedoOnly(size[1], size[2], size[3], 56)
            assertTrue(bands.speedHeight > 0)
            assertFalse(LayoutMath.overlaps(bands.speedTop, bands.speedBottom, bands.buttonsTop, bands.buttonsBottom))
            assertTrue(LayoutMath.buttonWidth(size[0], 8) >= 48 || size[0] < 400)
        }
    }
}
