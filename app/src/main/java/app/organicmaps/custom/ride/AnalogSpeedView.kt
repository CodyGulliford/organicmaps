package app.organicmaps.custom.ride

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Analog speedometer. The needle eases toward the latest speed. */
class AnalogSpeedView(context: Context) : View(context) {
    private val smoother = SpeedSmoother()
    private var maxKmh = 160f
    private var lastFrameMs = 0L
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 10f
        color = 0xFF1E88E5.toInt()
    }
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        strokeWidth = 3f
    }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textAlign = Paint.Align.CENTER
        textSize = 28f
    }
    private val needle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE53935.toInt()
        strokeWidth = 8f
        strokeCap = Paint.Cap.ROUND
    }
    private val readout = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textAlign = Paint.Align.CENTER
        textSize = 64f
        isFakeBoldText = true
    }
    private val face = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF101418.toInt() }

    fun setSpeedMps(speedMps: Float) {
        smoother.onSpeed(speedMps, System.currentTimeMillis())
        val kmh = speedMps * 3.6f
        if (kmh > maxKmh) maxKmh = ((kmh / 20f).toInt() + 1) * 20f
    }

    fun tick() {
        val now = System.currentTimeMillis()
        val dt = if (lastFrameMs == 0L) 16f else (now - lastFrameMs).toFloat()
        lastFrameMs = now
        val before = smoother.needleMps
        smoother.frame(now, dt)
        if (kotlin.math.abs(smoother.needleMps - before) > 0.01f) invalidate()
    }

    fun shownKmh(): Int = smoother.shownKmh

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), face)
        val size = min(width, height).toFloat()
        val cx = width / 2f
        val cy = height / 2f
        val radius = size * 0.42f
        label.textSize = (size * 0.045f).coerceIn(16f, 36f)
        readout.textSize = (size * 0.12f).coerceIn(28f, 84f)
        val oval = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawArc(oval, 135f, 270f, false, arc)
        var mark = 0
        while (mark <= maxKmh.toInt()) {
            val angle = Math.toRadians((135.0 + 270.0 * mark / maxKmh))
            val major = mark % 20 == 0
            val inner = radius - if (major) size * 0.06f else size * 0.03f
            val outer = radius - 4f
            canvas.drawLine(
                cx + cos(angle).toFloat() * inner,
                cy + sin(angle).toFloat() * inner,
                cx + cos(angle).toFloat() * outer,
                cy + sin(angle).toFloat() * outer,
                tick,
            )
            if (major) {
                canvas.drawText(
                    mark.toString(),
                    cx + cos(angle).toFloat() * (inner - size * 0.06f),
                    cy + sin(angle).toFloat() * (inner - size * 0.06f) + label.textSize / 3f,
                    label,
                )
            }
            mark += 10
        }
        val shownKmh = smoother.needleMps * 3.6f
        val needleAngle = Math.toRadians(135.0 + 270.0 * (shownKmh / maxKmh).coerceIn(0f, 1f))
        canvas.drawLine(
            cx,
            cy,
            cx + cos(needleAngle).toFloat() * radius * 0.78f,
            cy + sin(needleAngle).toFloat() * radius * 0.78f,
            needle,
        )
        canvas.drawText("${smoother.shownKmh}", cx, cy + readout.textSize * 0.9f, readout)
        canvas.drawText("km/h", cx, cy + readout.textSize * 1.35f, label)
    }
}
