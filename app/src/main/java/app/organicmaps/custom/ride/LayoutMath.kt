package app.organicmaps.custom.ride

/**
 * Deterministic bands for the speedometer, map, attribution and buttons.
 * All values are pixels. The map never shares a band with a control.
 */
data class RideBands(
    val speedTop: Int,
    val speedBottom: Int,
    val mapTop: Int,
    val mapBottom: Int,
    val attributionTop: Int,
    val attributionBottom: Int,
    val buttonsTop: Int,
    val buttonsBottom: Int,
) {
    val speedHeight: Int get() = speedBottom - speedTop
    val mapHeight: Int get() = mapBottom - mapTop
}

object LayoutMath {
    fun bands(
        width: Int,
        height: Int,
        insetLeft: Int,
        insetTop: Int,
        insetRight: Int,
        insetBottom: Int,
        largeSpeedometer: Boolean,
        buttonHeight: Int,
        attributionHeight: Int,
        compactSpeedHeight: Int,
    ): RideBands {
        val safeTop = insetTop.coerceAtLeast(0)
        val safeBottom = (height - insetBottom).coerceAtLeast(safeTop)
        val safeHeight = (safeBottom - safeTop).coerceAtLeast(1)
        val buttons = buttonHeight.coerceIn(1, safeHeight)
        val attribution = attributionHeight.coerceIn(1, (safeHeight - buttons).coerceAtLeast(1))
        val reserved = buttons + attribution
        val maxSpeed = (safeHeight - reserved - 1).coerceAtLeast(1)
        val speed = if (largeSpeedometer) {
            (safeHeight / 2).coerceIn(1, maxSpeed)
        } else {
            compactSpeedHeight.coerceIn(1, maxSpeed)
        }
        val speedTop = safeTop
        val speedBottom = speedTop + speed
        val buttonsBottom = safeBottom
        val buttonsTop = buttonsBottom - buttons
        val attributionBottom = buttonsTop
        val attributionTop = attributionBottom - attribution
        val mapTop = speedBottom
        val mapBottom = attributionTop.coerceAtLeast(mapTop + 1)
        // width and horizontal insets are applied by the caller when placing views.
        @Suppress("UNUSED_VARIABLE")
        val unused = width + insetLeft + insetRight
        return RideBands(
            speedTop = speedTop,
            speedBottom = speedBottom,
            mapTop = mapTop,
            mapBottom = mapBottom,
            attributionTop = attributionTop,
            attributionBottom = attributionBottom,
            buttonsTop = buttonsTop,
            buttonsBottom = buttonsBottom,
        )
    }

    fun overlaps(aTop: Int, aBottom: Int, bTop: Int, bBottom: Int): Boolean =
        aTop < bBottom && bTop < aBottom

    /** Full-screen speedometer above the button row. The map band collapses. */
    fun speedoOnly(
        height: Int,
        insetTop: Int,
        insetBottom: Int,
        buttonHeight: Int,
    ): RideBands {
        val safeTop = insetTop.coerceAtLeast(0)
        val safeBottom = (height - insetBottom).coerceAtLeast(safeTop + 2)
        val buttons = buttonHeight.coerceIn(1, (safeBottom - safeTop - 1).coerceAtLeast(1))
        val buttonsBottom = safeBottom
        val buttonsTop = buttonsBottom - buttons
        return RideBands(
            speedTop = safeTop,
            speedBottom = buttonsTop,
            mapTop = buttonsTop,
            mapBottom = buttonsTop,
            attributionTop = buttonsTop,
            attributionBottom = buttonsTop,
            buttonsTop = buttonsTop,
            buttonsBottom = buttonsBottom,
        )
    }

    fun buttonWidth(safeWidth: Int, buttonCount: Int): Int =
        (safeWidth / buttonCount.coerceAtLeast(1)).coerceAtLeast(1)
}
