package io.gitlab.coolreader_ng.project_s

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import java.util.*

class ReadingChartView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val barPaint = Paint().apply {
        isAntiAlias = true
    }
    
    private val textPaint = Paint().apply {
        isAntiAlias = true
        color = Color.GRAY
        textSize = Utils.convertUnits(12f, from = Utils.Units.DP, to = Utils.Units.PX)
        textAlign = Paint.Align.CENTER
    }

    // Data: List of days (last 7 days), each day is a list of (bookId, durationMillis)
    private var data: List<DayStats> = emptyList()
    private var maxDuration: Long = 1

    private val bookColors = mutableMapOf<Long, Int>()
    private val standardColors = intArrayOf(
        0xFF4285F4.toInt(), // Blue
        0xFFEA4335.toInt(), // Red
        0xFFFBBC05.toInt(), // Yellow
        0xFF34A853.toInt(), // Green
        0xFFAA00FF.toInt(), // Purple
        0xFFFF6D00.toInt(), // Orange
        0xFF00B8D4.toInt(), // Cyan
        0xFFD81B60.toInt(), // Pink
        0xFF1E88E5.toInt(), // Light Blue
        0xFF43A047.toInt(), // Dark Green
        0xFFF4511E.toInt(), // Deep Orange
        0xFFFB8C00.toInt(), // Amber
        0xFF3949AB.toInt(), // Indigo
        0xFF8E24AA.toInt(), // Dark Purple
        0xFFC0CA33.toInt()  // Lime
    )

    interface OnDayClickListener {
        fun onDayClick(dayStats: DayStats)
    }

    var onDayClickListener: OnDayClickListener? = null

    class DayStats(val label: String, val segments: List<Pair<Long, Long>>)

    fun setData(newData: List<DayStats>) {
        data = newData
        maxDuration = data.maxOfOrNull { day -> day.segments.sumOf { it.second } } ?: 1
        invalidate()
    }

    private fun getBookColor(bookId: Long): Int {
        return bookColors.getOrPut(bookId) {
            standardColors[bookColors.size % standardColors.size]
        }
    }

    private fun formatDuration(millis: Long): String {
        val seconds = millis / 1000
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return when {
            h > 0 -> "${h}h ${m}m"
            m > 0 -> "${m}m ${s}s"
            else -> "${s}s"
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (data.isEmpty()) return

        val leftPadding = Utils.convertUnits(16f, from = Utils.Units.DP, to = Utils.Units.PX)
        val rightPadding = Utils.convertUnits(48f, from = Utils.Units.DP, to = Utils.Units.PX)
        val bottomPadding = Utils.convertUnits(24f, from = Utils.Units.DP, to = Utils.Units.PX)
        val topPadding = Utils.convertUnits(16f, from = Utils.Units.DP, to = Utils.Units.PX)
        
        val chartWidth = width - leftPadding - rightPadding
        val chartHeight = height - bottomPadding - topPadding
        val baselineY = height - bottomPadding
        
        val barWidth = chartWidth / data.size
        val barSpacing = barWidth * 0.2f
        val actualBarWidth = barWidth - barSpacing

        // Draw scale markers on the right (Max and Max/2)
        textPaint.textAlign = Paint.Align.LEFT
        
        // Max label
        val topY = baselineY - chartHeight
        canvas.drawText(formatDuration(maxDuration), width - rightPadding + 4f, topY + 4f, textPaint)
        
        // Mid label
        val midY = baselineY - (chartHeight / 2)
        canvas.drawText(formatDuration(maxDuration / 2), width - rightPadding + 4f, midY + 4f, textPaint)
        
        // Thin lines
        barPaint.color = Color.LTGRAY
        barPaint.alpha = 50
        canvas.drawLine(leftPadding, topY, width - rightPadding, topY, barPaint)
        canvas.drawLine(leftPadding, midY, width - rightPadding, midY, barPaint)
        barPaint.alpha = 255

        textPaint.textAlign = Paint.Align.CENTER
        data.forEachIndexed { index, day ->
            val x = leftPadding + (index * barWidth) + (barSpacing / 2)
            var currentY = baselineY
            
            day.segments.forEach { (bookId, duration) ->
                val segmentHeight = (duration.toFloat() / maxDuration) * chartHeight
                val rect = RectF(x, currentY - segmentHeight, x + actualBarWidth, currentY)
                barPaint.color = getBookColor(bookId)
                canvas.drawRoundRect(rect, 4f, 4f, barPaint)
                currentY -= segmentHeight
            }
            
            // Draw label
            canvas.drawText(day.label, x + actualBarWidth / 2, height - 8f, textPaint)
        }
    }

    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        if (event.action == android.view.MotionEvent.ACTION_UP) {
            val leftPadding = Utils.convertUnits(16f, from = Utils.Units.DP, to = Utils.Units.PX)
            val rightPadding = Utils.convertUnits(48f, from = Utils.Units.DP, to = Utils.Units.PX)
            val chartWidth = width - leftPadding - rightPadding
            if (data.isNotEmpty()) {
                val barWidth = chartWidth / data.size
                val index = ((event.x - leftPadding) / barWidth).toInt()
                if (index in data.indices) {
                    onDayClickListener?.onDayClick(data[index])
                    return true
                }
            }
        }
        return true
    }
}
