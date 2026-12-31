package app.organicmaps.custom

import app.organicmaps.custom.ride.LayoutMath
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutMathTest {
    @Test
    fun bandsNeverOverlapOnPhoneAndCarSizes() {
        val sizes = listOf(
            intArrayOf(1080, 2400, 0, 80, 0, 60),
            intArrayOf(2400, 1080, 60, 0, 60, 40),
            intArrayOf(800, 480, 0, 0, 0, 0),
            intArrayOf(1920, 720, 0, 0, 0, 0),
            intArrayOf(1280, 720, 40, 20, 40, 20),
            intArrayOf(600, 720, 0, 0, 0, 0),
            intArrayOf(720, 1280, 0, 48, 0, 48),
        )
        for (size in sizes) {
            for (large in listOf(false, true)) {
                val bands = LayoutMath.bands(
                    width = size[0],
                    height = size[1],
                    insetLeft = size[2],
                    insetTop = size[3],
                    insetRight = size[4],
                    insetBottom = size[5],
                    largeSpeedometer = large,
                    buttonHeight = 56,
                    attributionHeight = 22,
                    compactSpeedHeight = 64,
                )
                assertTrue(bands.mapHeight > 0)
                assertFalse(LayoutMath.overlaps(bands.speedTop, bands.speedBottom, bands.mapTop, bands.mapBottom))
                assertFalse(LayoutMath.overlaps(bands.mapTop, bands.mapBottom, bands.attributionTop, bands.attributionBottom))
                assertFalse(LayoutMath.overlaps(bands.attributionTop, bands.attributionBottom, bands.buttonsTop, bands.buttonsBottom))
                assertTrue(bands.buttonsBottom <= size[1] - size[5])
                if (large) {
                    val safe = size[1] - size[3] - size[5]
                    assertTrue(bands.speedHeight <= safe / 2 + 1)
                }
            }
        }
    }
}
