package app.organicmaps.custom.track

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/** Two-thumb range slider. In single mode only the end thumb moves. */
class RangeSliderView(context: Context) : View(context) {
    var maxIndex: Int = 1
    var startIndex: Int = 0
    var endIndex: Int = 1
    var single: Boolean = false
    var onChange: (() -> Unit)? = null
    private var draggingStart = false
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF90A4AE.toInt()
        strokeWidth = 8f
    }
    private val active = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE53935.toInt()
        strokeWidth = 10f
    }
    private val thumb = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }

    override fun onDraw(canvas: Canvas) {
        val y = height / 2f
        val left = 24f
        val right = width - 24f
        canvas.drawLine(left, y, right, y, line)
        canvas.drawLine(xFor(startIndex), y, xFor(endIndex), y, active)
        if (!single) canvas.drawCircle(xFor(startIndex), y, 18f, thumb)
        canvas.drawCircle(xFor(endIndex), y, 18f, thumb)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN || event.action == MotionEvent.ACTION_MOVE) {
            val index = indexFor(event.x)
            if (event.action == MotionEvent.ACTION_DOWN) {
                draggingStart = !single && abs(index - startIndex) <= abs(index - endIndex)
            }
            if (single || !draggingStart) {
                endIndex = index.coerceIn(if (single) 1 else startIndex, maxIndex)
            } else {
                startIndex = index.coerceIn(0, endIndex)
            }
            onChange?.invoke()
            invalidate()
            return true
        }
        return super.onTouchEvent(event)
    }

    private fun xFor(index: Int): Float {
        val span = (width - 48f).coerceAtLeast(1f)
        return 24f + span * index / maxIndex.coerceAtLeast(1)
    }

    private fun indexFor(x: Float): Int {
        val span = (width - 48f).coerceAtLeast(1f)
        val t = ((x - 24f) / span).coerceIn(0f, 1f)
        return (t * maxIndex).toInt()
    }
}
