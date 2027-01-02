package app.organicmaps.custom.map

/**
 * Places the followed location at a fixed screen anchor.
 * MapLibre centres the camera target in the padded viewport, so the padding
 * is computed once from the anchor and the stable insets. It is not added again
 * on top of an earlier padding.
 */
data class FollowPadding(val left: Int, val top: Int, val right: Int, val bottom: Int)

object FollowCamera {
    const val ANCHOR_3D = 0.70f
    const val ANCHOR_FLAT = 0.50f

    fun anchorFraction(mode: ViewMode): Float =
        if (mode == ViewMode.FOLLOW_3D) ANCHOR_3D else ANCHOR_FLAT

    fun padding(
        mapWidth: Int,
        mapHeight: Int,
        mode: ViewMode,
        stableLeft: Int,
        stableTop: Int,
        stableRight: Int,
        stableBottom: Int,
    ): FollowPadding {
        val left = stableLeft.coerceAtLeast(0)
        val topInset = stableTop.coerceAtLeast(0)
        val right = stableRight.coerceAtLeast(0)
        val bottom = stableBottom.coerceAtLeast(0)
        val usableTop = topInset
        val usableBottom = (mapHeight - bottom).coerceAtLeast(usableTop + 1)
        val usableHeight = usableBottom - usableTop
        val anchorY = usableTop + usableHeight * anchorFraction(mode)
        // Centre of the padded viewport should land on anchorY.
        // paddedCentre = top + (mapHeight - top - bottom) / 2
        // Solve for top, then keep the stable top inset as a minimum.
        val desiredTop = (2f * anchorY - mapHeight + bottom).toInt()
        val top = desiredTop.coerceAtLeast(topInset).coerceAtMost((mapHeight - bottom - 1).coerceAtLeast(0))
        return FollowPadding(left, top, right, bottom)
    }

    /** Screen point of the camera target after this padding is applied once. */
    fun projectedAnchor(mapWidth: Int, mapHeight: Int, padding: FollowPadding): Pair<Float, Float> {
        val x = padding.left + (mapWidth - padding.left - padding.right) / 2f
        val y = padding.top + (mapHeight - padding.top - padding.bottom) / 2f
        return x to y
    }
}
