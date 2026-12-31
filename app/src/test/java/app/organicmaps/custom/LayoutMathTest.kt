package app.organicmaps.custom

import app.organicmaps.custom.ride.Box
import app.organicmaps.custom.ride.LayoutMath
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutMathTest {
    @Test
    fun splitLayoutKeepsSpeedoButtonsAndArrowApart() {
        val sizes = listOf(
            intArrayOf(1080, 2400, 0, 80, 0, 60),
            intArrayOf(2400, 1080, 60, 0, 60, 40),
            intArrayOf(800, 480, 0, 0, 0, 0),
            intArrayOf(1280, 720, 40, 20, 40, 20),
            intArrayOf(1920, 720, 0, 0, 0, 0),
            intArrayOf(480, 800, 0, 0, 0, 0),
            intArrayOf(600, 400, 0, 0, 0, 0),
        )
        for (size in sizes) {
            for (left in listOf(true, false)) {
                for (large in listOf(false, true)) {
                    val layout = LayoutMath.split(
                        width = size[0],
                        height = size[1],
                        insetLeft = size[2],
                        insetTop = size[3],
                        insetRight = size[4],
                        insetBottom = size[5],
                        speedOnLeft = left,
                        largeSpeedometer = large,
                        speedoOnly = false,
                        buttonSize = 48,
                        buttonGap = 8,
                        leftCount = 5,
                        rightCount = 6,
                        attributionHeight = 22,
                    )
                    assertTrue(layout.map.width > 0 && layout.map.height > 0)
                    assertFalse(layout.speed.overlaps(layout.map))
                    assertTrue(layout.arrowSafe == layout.map)
                    assertFalse(layout.attribution.overlaps(layout.speed))
                    val buttons = layout.leftButtons + layout.rightButtons
                    for (button in buttons) {
                        assertFalse(button.overlaps(layout.speed))
                        assertTrue(button.left >= layout.map.left && button.right <= layout.map.right)
                        assertTrue(button.top >= layout.map.top && button.bottom <= layout.map.bottom)
                        assertFalse(button.overlaps(layout.attribution))
                    }
                    for (i in buttons.indices) {
                        for (j in i + 1 until buttons.size) {
                            assertFalse(buttons[i].overlaps(buttons[j]))
                        }
                    }
                    if (large) {
                        val safeWidth = size[0] - size[2] - size[4]
                        assertTrue(layout.speed.width <= safeWidth / 2 + 1)
                    }
                }
            }
        }
    }

    @Test
    fun speedoOnlyKeepsSideButtonsApart() {
        val layout = LayoutMath.split(
            width = 800,
            height = 480,
            insetLeft = 0,
            insetTop = 0,
            insetRight = 0,
            insetBottom = 0,
            speedOnLeft = true,
            largeSpeedometer = true,
            speedoOnly = true,
            buttonSize = 48,
            buttonGap = 8,
            leftCount = 5,
            rightCount = 3,
            attributionHeight = 22,
        )
        assertTrue(layout.speed.width == 800)
        val buttons = layout.leftButtons + layout.rightButtons
        for (i in buttons.indices) {
            for (j in i + 1 until buttons.size) {
                assertFalse(buttons[i].overlaps(buttons[j]))
            }
        }
        assertFalse(Box(0, 0, 1, 1).overlaps(Box(2, 2, 3, 3)))
    }
}
