package com.geek.deepseekbalance.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import com.geek.deepseekbalance.data.SpendAnalytics
import com.geek.deepseekbalance.data.WidgetTheme

/**
 * Renders a crisp, high-DPI minimalist 7-bar token usage sparkline bitmap for 2x2, 4x1, and 4x2 widgets.
 * Highlights today's bar (rightmost) in DeepSeek electric blue; falls back cleanly to daily spend
 * or minimal baseline ticks when token history is still empty.
 */
object WidgetSparklineRenderer {

    fun renderTokenBars(
        analytics: SpendAnalytics,
        theme: WidgetTheme,
        widthPx: Int = 420,
        heightPx: Int = 96
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val isLight = theme == WidgetTheme.LIGHT
        val isFrosted = theme == WidgetTheme.FROSTED

        val pastColor = when {
            isLight -> 0xFFC5D2E2.toInt()
            isFrosted -> 0x66CBD5E1
            else -> 0xFF2B3E59.toInt()
        }
        val emptyColor = when {
            isLight -> 0xFFDCE5F0.toInt()
            isFrosted -> 0x33FFFFFF
            else -> 0xFF1A2434.toInt()
        }
        val baselineColor = when {
            isLight -> 0xFFD5E0EC.toInt()
            isFrosted -> 0x30FFFFFF
            else -> 0xFF1E293B.toInt()
        }
        val todayTopColor = if (isLight) 0xFF3B82F6.toInt() else 0xFF60A5FA.toInt()
        val todayBottomColor = if (isLight) 0xFF1D4ED8.toInt() else 0xFF2563EB.toInt()

        val points = analytics.points7d
        val count = 7
        val values = DoubleArray(count) { 0.0 }

        val hasAnyTokens = points.any { it.tokens > 0L } || (analytics.todayTokens ?: 0L) > 0L
        if (points.size == count) {
            for (i in 0 until count) {
                val pt = points[i]
                values[i] = if (hasAnyTokens) {
                    if (pt.isToday && pt.tokens == 0L && (analytics.todayTokens ?: 0L) > 0L) {
                        (analytics.todayTokens ?: 0L).toDouble()
                    } else {
                        pt.tokens.toDouble()
                    }
                } else {
                    if (pt.isToday && pt.spent <= 0.0 && analytics.todaySpend > 0.0) {
                        analytics.todaySpend
                    } else {
                        pt.spent
                    }
                }
            }
        } else {
            values[count - 1] = (analytics.todayTokens ?: 0L).toDouble().takeIf { it > 0.0 }
                ?: analytics.todaySpend
        }

        val maxVal = values.maxOrNull() ?: 0.0

        val padH = 4f
        val padTop = heightPx * 0.08f
        val padBottom = heightPx * 0.07f
        val bottomY = heightPx - padBottom
        val usableH = bottomY - padTop

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = baselineColor
            strokeWidth = 2f
            style = Paint.Style.STROKE
        }
        canvas.drawLine(padH, bottomY, widthPx - padH, bottomY, linePaint)

        val pastPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pastColor
            style = Paint.Style.FILL
        }
        val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = emptyColor
            style = Paint.Style.FILL
        }
        val todayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        val slotW = (widthPx - padH * 2f) / count
        val barW = slotW * 0.54f
        val radius = (barW * 0.35f).coerceIn(4f, 10f)
        val rect = RectF()

        for (i in 0 until count) {
            val isToday = i == count - 1
            val cx = padH + slotW * i + slotW * 0.5f
            val left = cx - barW * 0.5f
            val right = cx + barW * 0.5f
            val v = values[i]

            if (v > 0.0001 && maxVal > 0.0) {
                val ratio = (v / maxVal).toFloat().coerceIn(0.16f, 1f)
                val barH = (usableH * ratio).coerceAtLeast(heightPx * 0.16f)
                val top = bottomY - barH
                rect.set(left, top, right, bottomY)

                if (isToday) {
                    todayPaint.shader = LinearGradient(
                        0f, top, 0f, bottomY,
                        todayTopColor,
                        todayBottomColor,
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawRoundRect(rect, radius, radius, todayPaint)
                } else {
                    canvas.drawRoundRect(rect, radius, radius, pastPaint)
                }
            } else {
                val flatH = if (isToday) heightPx * 0.11f else heightPx * 0.09f
                rect.set(left, bottomY - flatH, right, bottomY)
                canvas.drawRoundRect(rect, radius * 0.5f, radius * 0.5f, emptyPaint)
            }
        }

        return bitmap
    }
}
