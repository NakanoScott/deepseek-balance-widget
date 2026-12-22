package com.geek.deepseekbalance.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import com.geek.deepseekbalance.data.DailySpendPoint
import java.util.Locale

class SpendChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var points: List<DailySpendPoint> = emptyList()
    private val density = resources.displayMetrics.density
    private val scaledDensity = resources.displayMetrics.scaledDensity

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF1A2434.toInt()
        strokeWidth = 1f * density
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(4f * density, 4f * density), 0f)
    }

    private val baselinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF202D40.toInt()
        strokeWidth = 1f * density
        style = Paint.Style.STROKE
    }

    private val barPastPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF2D415E.toInt()
        style = Paint.Style.FILL
    }

    private val barEmptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF1A2332.toInt()
        style = Paint.Style.FILL
    }

    private val barTodayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val labelMutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF64748B.toInt()
        textSize = 10.5f * scaledDensity
        typeface = Typeface.MONOSPACE
        textAlign = Paint.Align.CENTER
    }

    private val labelTodayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE2E8F0.toInt()
        textSize = 10.5f * scaledDensity
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    private val valueLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF94A3B8.toInt()
        textSize = 10f * scaledDensity
        typeface = Typeface.MONOSPACE
        textAlign = Paint.Align.CENTER
    }

    private val valueTodayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF60A5FA.toInt()
        textSize = 10f * scaledDensity
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }

    private val barRect = RectF()

    fun setData(data: List<DailySpendPoint>) {
        points = data
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (points.isEmpty()) return

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val padH = 4f * density
        val topArea = 18f * density
        val bottomArea = 22f * density
        val chartBottom = h - bottomArea
        val chartHeight = (chartBottom - topArea).coerceAtLeast(16f * density)

        // Subtle mid dashed hairline & solid baseline
        val midY = topArea + chartHeight * 0.5f
        canvas.drawLine(padH, midY, w - padH, midY, gridPaint)
        canvas.drawLine(padH, chartBottom, w - padH, chartBottom, baselinePaint)

        val count = points.size
        val usableW = w - padH * 2f
        val slotW = usableW / count
        val barW = (slotW * 0.44f).coerceIn(10f * density, 24f * density)
        val radius = 5f * density

        val maxSpent = points.maxOfOrNull { it.spent } ?: 0.0
        val peakIndex = if (maxSpent > 0.004) points.indexOfFirst { it.spent == maxSpent } else -1

        for (i in 0 until count) {
            val pt = points[i]
            val cx = padH + slotW * i + slotW * 0.5f
            val left = cx - barW * 0.5f
            val right = cx + barW * 0.5f

            if (pt.spent > 0.004 && maxSpent > 0.0) {
                val ratio = (pt.spent / maxSpent).toFloat().coerceIn(0.08f, 1f)
                val barH = (chartHeight * ratio).coerceAtLeast(6f * density)
                val top = chartBottom - barH
                barRect.set(left, top, right, chartBottom)

                if (pt.isToday) {
                    barTodayPaint.shader = LinearGradient(
                        0f, top, 0f, chartBottom,
                        0xFF60A5FA.toInt(),
                        0xFF2563EB.toInt(),
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawRoundRect(barRect, radius, radius, barTodayPaint)
                } else {
                    canvas.drawRoundRect(barRect, radius, radius, barPastPaint)
                }

                if (pt.isToday || i == peakIndex) {
                    val txt = formatCompact(pt.spent)
                    canvas.drawText(
                        txt,
                        cx,
                        (top - 5f * density).coerceAtLeast(11f * scaledDensity),
                        if (pt.isToday) valueTodayPaint else valueLabelPaint
                    )
                }
            } else {
                val flatH = 3f * density
                barRect.set(left, chartBottom - flatH, right, chartBottom)
                canvas.drawRoundRect(barRect, 2f * density, 2f * density, barEmptyPaint)
            }

            val labelPaint = if (pt.isToday) labelTodayPaint else labelMutedPaint
            canvas.drawText(pt.label, cx, h - 4f * density, labelPaint)
        }
    }

    private fun formatCompact(v: Double): String {
        return if (v >= 100.0) {
            String.format(Locale.US, "%.0f", v)
        } else if (v >= 10.0) {
            String.format(Locale.US, "%.1f", v)
        } else {
            String.format(Locale.US, "%.2f", v)
        }
    }
}
