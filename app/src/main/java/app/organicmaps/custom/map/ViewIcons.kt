package app.organicmaps.custom.map

import app.organicmaps.custom.R

object ViewIcons {
    fun icon(mode: ViewMode): Int = when (mode) {
        ViewMode.NORTH -> R.drawable.ic_explore
        ViewMode.HEADING -> R.drawable.ic_navigation
        ViewMode.FOLLOW_3D -> R.drawable.ic_3d_rotation
    }
}
