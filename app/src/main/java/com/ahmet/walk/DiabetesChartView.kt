package com.ahmet.walk

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Color
import android.view.View
import org.json.JSONArray
import java.util.Calendar
import java.util.Date
import java.text.SimpleDateFormat
import java.util.Locale

class DiabetesChartView(context: Context, private val records: JSONArray, private val days: Int) : View(context) {
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.DKGRAY; textSize = 11f }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.LTGRAY; strokeWidth = 1f }
    private val fastingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(28, 117, 83); strokeWidth = 4f; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val postPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(45, 112, 180); strokeWidth = 4f; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dateFormat = SimpleDateFormat(if (days <= 7) "EEE" else if (days <= 31) "dd/MM" else "MMM", Locale("tr", "TR"))

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val left = 52f; val right = width - 18f; val top = 24f; val bottom = height - 38f
        val now = System.currentTimeMillis()
        val start = Calendar.getInstance().apply { timeInMillis = now; add(Calendar.DAY_OF_YEAR, -(days - 1)); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        data class DayValue(val day: Long, var fasting: Double? = null, var post: Double? = null)
        val daily = linkedMapOf<String, DayValue>()
        val cal = Calendar.getInstance()
        for (i in 0 until records.length()) {
            val r = records.optJSONObject(i) ?: continue
            val ts = r.optLong("date")
            if (ts < start || ts > now) continue
            val key = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(ts))
            val item = daily.getOrPut(key) { DayValue(ts) }
            val legacy = r.optDouble("glucose", 0.0)
            val fasting = r.optDouble("glucose_fasting", Double.NaN).takeIf { !it.isNaN() }
                ?: legacy.takeIf { it > 0 && r.optString("meal_state").contains("Açlık") }
            val post = r.optDouble("glucose_postmeal", Double.NaN).takeIf { !it.isNaN() }
                ?: legacy.takeIf { it > 0 && r.optString("meal_state").contains("Tokluk") }
            if (fasting != null) item.fasting = fasting
            if (post != null) item.post = post
        }
        val values = daily.values.sortedBy { it.day }
        val maxValue = (values.flatMap { listOfNotNull(it.fasting, it.post) }.maxOrNull() ?: 200.0).coerceAtLeast(200.0) * 1.15
        val minValue = 0.0
        for (i in 0..4) {
            val y = bottom - (bottom - top) * i / 4f
            canvas.drawLine(left, y, right, y, gridPaint)
            textPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText(((maxValue * i / 4f).toInt()).toString(), left - 8f, y + 4f, textPaint)
        }
        fun x(index: Int): Float = if (values.size <= 1) (left + right) / 2f else left + (right - left) * index / (values.size - 1)
        fun y(value: Double): Float = bottom - ((value - minValue) / (maxValue - minValue) * (bottom - top)).toFloat()
        fun drawSeries(selector: (DayValue) -> Double?, paint: Paint) {
            val path = Path(); var started = false
            values.forEachIndexed { index, item ->
                val v = selector(item)
                if (v != null) {
                    if (!started) { path.moveTo(x(index), y(v)); started = true } else path.lineTo(x(index), y(v))
                    dotPaint.color = paint.color
                    canvas.drawCircle(x(index), y(v), 5f, dotPaint)
                } else if (started) { canvas.drawPath(path, paint); path.reset(); started = false }
            }
            if (started) canvas.drawPath(path, paint)
        }
        drawSeries({ it.fasting }, fastingPaint)
        drawSeries({ it.post }, postPaint)
        textPaint.textAlign = Paint.Align.CENTER
        if (values.isNotEmpty()) {
            canvas.drawText(dateFormat.format(Date(values.first().day)), left, height - 12f, textPaint)
            if (values.size > 1) canvas.drawText(dateFormat.format(Date(values.last().day)), right, height - 12f, textPaint)
        } else {
            textPaint.textAlign = Paint.Align.CENTER
            canvas.drawText("Bu dönemde henüz kayıt yok", (left + right) / 2f, (top + bottom) / 2f, textPaint)
        }
    }
}
