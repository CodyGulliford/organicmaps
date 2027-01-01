package app.organicmaps.custom.ride

data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    fun overlaps(other: Box): Boolean =
        left < other.right && other.left < right && top < other.bottom && other.top < bottom
}

data class SplitLayout(
    val speed: Box,
    val map: Box,
    val attribution: Box,
    val dividerX: Int,
    val leftButtons: List<Box>,
    val rightButtons: List<Box>,
    val arrowSafe: Box,
)

object LayoutMath {
    fun split(
        width: Int,
        height: Int,
        insetLeft: Int,
        insetTop: Int,
        insetRight: Int,
        insetBottom: Int,
        speedOnLeft: Boolean,
        largeSpeedometer: Boolean,
        speedoOnly: Boolean,
        buttonSize: Int,
        buttonGap: Int,
        leftCount: Int,
        rightCount: Int,
        attributionHeight: Int,
        compactSpeedFraction: Float = 0.28f,
    ): SplitLayout {
        val safeLeft = insetLeft.coerceAtLeast(0)
        val safeTop = insetTop.coerceAtLeast(0)
        val safeRight = (width - insetRight).coerceAtLeast(safeLeft + 2)
        val safeBottom = (height - insetBottom).coerceAtLeast(safeTop + 2)
        val safeWidth = safeRight - safeLeft
        val safeHeight = safeBottom - safeTop

        val speedWidth = if (speedoOnly) {
            safeWidth
        } else if (largeSpeedometer) {
            safeWidth / 2
        } else {
            (safeWidth * compactSpeedFraction).toInt().coerceIn(1, safeWidth / 2)
        }
        val speed = if (speedoOnly || speedOnLeft) {
            Box(safeLeft, safeTop, safeLeft + speedWidth, safeBottom)
        } else {
            Box(safeRight - speedWidth, safeTop, safeRight, safeBottom)
        }
        val map = if (speedoOnly) {
            Box(safeLeft, safeTop, safeLeft, safeTop)
        } else if (speedOnLeft) {
            Box(speed.right, safeTop, safeRight, safeBottom)
        } else {
            Box(safeLeft, safeTop, speed.left, safeBottom)
        }

        val host = if (speedoOnly) Box(safeLeft, safeTop, safeRight, safeBottom) else map
        val size = fitButton(buttonSize, buttonGap, host.height, maxOf(leftCount, rightCount))
        val leftButtons = column(host.left + buttonGap, host.top + buttonGap, size, buttonGap, leftCount)
        val rightButtons = column(host.right - buttonGap - size, host.top + buttonGap, size, buttonGap, rightCount)
        val attrTop = (host.bottom - attributionHeight).coerceAtLeast(host.top)
        val attrLeft = (leftButtons.firstOrNull()?.right ?: host.left) + buttonGap
        val attrRight = (rightButtons.firstOrNull()?.left ?: host.right) - buttonGap
        val attribution = if (speedoOnly) {
            Box(host.left, host.bottom, host.left, host.bottom)
        } else {
            Box(attrLeft.coerceAtMost(attrRight), attrTop, attrRight.coerceAtLeast(attrLeft), host.bottom)
        }
        val arrowSafe = if (speedoOnly) host else map
        return SplitLayout(speed, map, attribution, if (speedOnLeft) speed.right else speed.left, leftButtons, rightButtons, arrowSafe)
    }

    /**
     * Car surface layout. Map and speedometer always use the full surface.
     * Stable-area insets only pad the arrow and the speed readout.
     */
    fun carSurface(
        width: Int,
        height: Int,
        speedOnLeft: Boolean,
        largeSpeedometer: Boolean,
        speedoOnly: Boolean,
        attributionHeight: Int,
    ): SplitLayout = split(
        width = width,
        height = height,
        insetLeft = 0,
        insetTop = 0,
        insetRight = 0,
        insetBottom = 0,
        speedOnLeft = speedOnLeft,
        largeSpeedometer = largeSpeedometer,
        speedoOnly = speedoOnly,
        buttonSize = 1,
        buttonGap = 0,
        leftCount = 0,
        rightCount = 0,
        attributionHeight = attributionHeight,
    )

    fun stablePadding(panel: Box, stableLeft: Int, stableTop: Int, stableRight: Int, stableBottom: Int): Box {
        return Box(
            left = (stableLeft - panel.left).coerceAtLeast(0),
            top = (stableTop - panel.top).coerceAtLeast(0),
            right = (panel.right - stableRight).coerceAtLeast(0),
            bottom = (panel.bottom - stableBottom).coerceAtLeast(0),
        )
    }

    fun overlaps(a: Box, b: Box): Boolean = a.overlaps(b)

    private fun fitButton(requested: Int, gap: Int, hostHeight: Int, count: Int): Int {
        if (count <= 0) return requested.coerceAtLeast(1)
        val available = hostHeight - gap * (count + 1)
        return requested.coerceAtMost((available / count).coerceAtLeast(1)).coerceAtLeast(1)
    }

    private fun column(left: Int, top: Int, size: Int, gap: Int, count: Int): List<Box> {
        val boxes = ArrayList<Box>(count)
        var y = top
        repeat(count) {
            boxes.add(Box(left, y, left + size, y + size))
            y += size + gap
        }
        return boxes
    }
}
