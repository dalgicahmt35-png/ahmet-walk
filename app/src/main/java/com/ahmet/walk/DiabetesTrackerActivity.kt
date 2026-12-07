package com.ahmet.walk

import android.app.Activity
import android.app.DatePickerDialog
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.content.Intent
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Calendar
import java.util.Locale

class DiabetesTrackerActivity : Activity() {
    private val periods = listOf("Sabah", "Öğle", "Akşam", "Gece")
    private val manualFields = listOf("fasting", "units", "postmeal")
    private val manualLabels = listOf("Açlık şekeri", "İnsülin", "Tokluk şekeri")
    private val manualInputs = mutableMapOf<String, EditText>()
    private lateinit var recordsBox: LinearLayout
    private lateinit var periodSpinner: Spinner
    private lateinit var glucoseInput: EditText
    private lateinit var insulinTypeInput: EditText
    private lateinit var unitsInput: EditText
    private lateinit var mealStateSpinner: Spinner
    private lateinit var noteInput: EditText
    private lateinit var selectedDateButton: Button
    private val selectedRecordDate = Calendar.getInstance()
    private val dateFormat = SimpleDateFormat("HH:mm", Locale("tr", "TR"))
    private val dayFormat = SimpleDateFormat("EEEE, dd MMMM yyyy", Locale("tr", "TR"))
    private val dayKeyFormat = SimpleDateFormat("yyyy-MM-dd", Locale("tr", "TR"))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        refreshRecords()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(16), dp(12), dp(20))
            setBackgroundColor(Color.rgb(241, 246, 243))
        }
        root.addView(TextView(this).apply {
            text = "DİYABET TAKİBİ"
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.rgb(22, 105, 65))
        })
        root.addView(TextView(this).apply {
            text = "Ölçüm değerlerini ilgili öğün ve alana elle gir."
            textSize = 12f
            setTextColor(Color.DKGRAY)
            setPadding(0, dp(5), 0, dp(12))
        })

        val table = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(8), dp(6), dp(8))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.LTGRAY)
            }
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        header.addView(TextView(this).apply {
            text = "ÖĞÜN"; textSize = 10f; gravity = android.view.Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
        }, LinearLayout.LayoutParams(dp(48), dp(48)))
        manualLabels.forEach { heading ->
            header.addView(TextView(this).apply {
                text = heading; textSize = 10f; gravity = android.view.Gravity.CENTER
                setTypeface(null, Typeface.BOLD); setTextColor(Color.rgb(35, 75, 55))
            }, LinearLayout.LayoutParams(0, dp(48), 1f))
        }
        table.addView(header)

        periods.forEach { meal ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, dp(4), 0, dp(4))
            }
            row.addView(TextView(this).apply {
                text = meal; textSize = 11f; gravity = android.view.Gravity.CENTER
                setTypeface(null, Typeface.BOLD); setTextColor(Color.rgb(22, 105, 65))
            }, LinearLayout.LayoutParams(dp(48), dp(90)))
            manualFields.forEachIndexed { index, field ->
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = android.view.Gravity.CENTER
                    setPadding(dp(2), 0, dp(2), 0)
                }
                val input = EditText(this).apply {
                    hint = "Değer"
                    textSize = 14f
                    gravity = android.view.Gravity.CENTER
                    maxLines = 1
                    inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                    setPadding(dp(2), dp(4), dp(2), dp(4))
                    contentDescription = "$meal ${manualLabels[index]} değeri"
                }
                manualInputs["$meal|$field"] = input
                cell.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))
                row.addView(cell, LinearLayout.LayoutParams(0, dp(80), 1f))
            }
            table.addView(row)
            table.addView(View(this).apply { setBackgroundColor(Color.rgb(232, 238, 233)) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        }
        root.addView(table)

        root.addView(Button(this).apply {
            text = "Elle girilen değerleri kaydet"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(22, 105, 65))
            setOnClickListener { saveManualValues() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply { topMargin = dp(10) })

        root.addView(Button(this).apply {
            text = "🎙 İstediğim zaman sesli kayıt yap"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(40, 105, 145))
            setOnClickListener { startActivity(Intent(this@DiabetesTrackerActivity, VoiceDiabetesEntryActivity::class.java)) }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply { topMargin = dp(8) })

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(Button(this).apply {
            text = "PDF oluştur ve paylaş"; isAllCaps = false
            setOnClickListener { sharePdf() }
        }, LinearLayout.LayoutParams(0, dp(50), 1f).apply { rightMargin = dp(5) })
        actions.addView(Button(this).apply {
            text = "Geri dön"; isAllCaps = false
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(0, dp(50), 1f).apply { leftMargin = dp(5) })
        root.addView(actions)

        val history = card()
        history.addView(sectionTitle("GEÇMİŞ KAYITLAR"))
        history.addView(TextView(this).apply {
            text = "Elle ve sesli kayıtların geçmişi burada görüntülenir."
            textSize = 11f; setTextColor(Color.GRAY); setPadding(0, 0, 0, dp(8))
        })
        recordsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        history.addView(recordsBox)
        root.addView(history, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })

        setContentView(ScrollView(this).apply { addView(root) })
        loadManualTodayValues()
    }

    private fun saveManualValues() {
        val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
        val all = readRecords()
        val now = System.currentTimeMillis()
        val dayStart = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        var saved = 0
        for (meal in periods) {
            var target: JSONObject? = null
            for (i in 0 until all.length()) {
                val item = all.optJSONObject(i) ?: continue
                val date = item.optLong("date")
                if (date >= dayStart && date < dayStart + 86400000L && item.optString("period") == meal) {
                    target = item
                    break
                }
            }
            for (field in manualFields) {
                val raw = manualInputs["$meal|$field"]?.text?.toString()?.trim().orEmpty()
                if (raw.isBlank()) continue
                val value = raw.replace(',', '.').toDoubleOrNull() ?: continue
                val valid = if (field == "units") value in 0.0..300.0 else value in 20.0..800.0
                if (!valid) continue
                if (target == null) {
                    target = JSONObject().apply {
                        put("id", now); put("date", now); put("period", meal)
                        put("glucose", 0.0); put("glucose_fasting", 0.0); put("glucose_postmeal", 0.0)
                        put("units", 0.0); put("glucose_unit", "mg/dL")
                        put("insulin_type", "Elle kayıt"); put("source", "manual_cells")
                    }
                    all.put(target)
                }
                target.put("id", now)
                target.put("date", now)
                target.put("source", "manual_cells")
                when (field) {
                    "fasting" -> { target.put("glucose", value); target.put("glucose_fasting", value); target.put("meal_state", "Açlık ölçümü") }
                    "postmeal" -> target.put("glucose_postmeal", value)
                    "units" -> target.put("units", value)
                }
                saved++
            }
        }
        prefs.edit().putString("diabetes_records", all.toString()).commit()
        refreshRecords()
        Toast.makeText(this, if (saved > 0) "$saved alan kaydedildi." else "Kaydedilecek geçerli değer yok.", Toast.LENGTH_LONG).show()
    }

    private fun loadManualTodayValues() {
        val all = readRecords()
        val now = System.currentTimeMillis()
        val dayStart = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        for (i in 0 until all.length()) {
            val r = all.optJSONObject(i) ?: continue
            val date = r.optLong("date")
            if (date < dayStart || date >= dayStart + 86400000L) continue
            val meal = r.optString("period")
            if (meal !in periods) continue
            val fasting = r.optDouble("glucose_fasting", -1.0).takeIf { it > 0 }
                ?: r.optDouble("glucose", 0.0).takeIf { it > 0 && r.optString("meal_state").contains("Açlık") }
            val postmeal = r.optDouble("glucose_postmeal", -1.0).takeIf { it > 0 }
                ?: r.optDouble("glucose", 0.0).takeIf { it > 0 && r.optString("meal_state").contains("Tokluk") }
            fasting?.let { manualInputs["$meal|fasting"]?.setText(if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()) }
            postmeal?.let { manualInputs["$meal|postmeal"]?.setText(if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()) }
            r.optDouble("units", 0.0).takeIf { it > 0 }?.let { manualInputs["$meal|units"]?.setText(if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()) }
        }
    }

    private fun saveRecord() {
        val glucose = glucoseInput.text.toString().trim()
        val units = unitsInput.text.toString().trim()
        if (glucose.isBlank() || units.isBlank()) {
            Toast.makeText(this, "Kan şekeri ve insülin ünitesi alanlarını doldur.", Toast.LENGTH_LONG).show()
            return
        }
        val glucoseValue = glucose.replace(',', '.').toDoubleOrNull()
        val unitsValue = units.replace(',', '.').toDoubleOrNull()
        if (glucoseValue == null || glucoseValue <= 0 || unitsValue == null || unitsValue < 0) {
            Toast.makeText(this, "Geçerli sayısal değer gir.", Toast.LENGTH_LONG).show()
            return
        }
        val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
        val all = readRecords()
        val record = JSONObject().apply {
            put("id", System.currentTimeMillis())
            val recordCalendar = (selectedRecordDate.clone() as Calendar).apply {
                val now = Calendar.getInstance()
                set(Calendar.HOUR_OF_DAY, now.get(Calendar.HOUR_OF_DAY))
                set(Calendar.MINUTE, now.get(Calendar.MINUTE))
                set(Calendar.SECOND, now.get(Calendar.SECOND))
                set(Calendar.MILLISECOND, 0)
            }
            put("date", recordCalendar.timeInMillis)
            put("period", periodSpinner.selectedItem.toString())
            put("glucose", glucoseValue)
            put("glucose_unit", "mg/dL")
            put("meal_state", mealStateSpinner.selectedItem.toString())
            put("insulin_type", insulinTypeInput.text.toString().trim())
            put("units", unitsValue)
            put("note", noteInput.text.toString().trim())
        }
        all.put(record)
        prefs.edit().putString("diabetes_records", all.toString()).apply()
        glucoseInput.text.clear()
        insulinTypeInput.text.clear()
        unitsInput.text.clear()
        noteInput.text.clear()
        selectedRecordDate.timeInMillis = System.currentTimeMillis()
        updateSelectedDateButton()
        refreshRecords()
        Toast.makeText(this, "Kayıt günlüğe eklendi.", Toast.LENGTH_SHORT).show()
    }


    private fun showRecordDatePicker() {
        DatePickerDialog(
            this,
            { _, year, month, dayOfMonth ->
                selectedRecordDate.set(year, month, dayOfMonth)
                updateSelectedDateButton()
            },
            selectedRecordDate.get(Calendar.YEAR),
            selectedRecordDate.get(Calendar.MONTH),
            selectedRecordDate.get(Calendar.DAY_OF_MONTH)
        ).apply {
            datePicker.maxDate = System.currentTimeMillis()
            show()
        }
    }

    private fun updateSelectedDateButton() {
        if (::selectedDateButton.isInitialized) {
            selectedDateButton.text = dayFormat.format(selectedRecordDate.time)
                .replaceFirstChar { it.uppercase(Locale("tr", "TR")) }
        }
    }

    private fun readRecords(): JSONArray {
        return try {
            JSONArray(getSharedPreferences("AhmetWalk", MODE_PRIVATE).getString("diabetes_records", "[]"))
        } catch (_: Exception) { JSONArray() }
    }

    private fun refreshRecords() {
        if (!::recordsBox.isInitialized) return
        recordsBox.removeAllViews()
        val all = readRecords()
        if (all.length() == 0) {
            recordsBox.addView(TextView(this).apply {
                text = "Henüz diyabet kaydı yok."
                textSize = 14f
                setTextColor(Color.GRAY)
            })
            return
        }

        val grouped = mutableMapOf<String, MutableList<JSONObject>>()
        val dayDates = mutableMapOf<String, Long>()
        for (i in 0 until all.length()) {
            val record = all.optJSONObject(i) ?: continue
            val timestamp = record.optLong("date")
            val key = dayKeyFormat.format(Date(timestamp))
            grouped.getOrPut(key) { mutableListOf() }.add(record)
            dayDates[key] = timestamp
        }

        grouped.keys.sortedDescending().forEach { dayKey ->
            val dayRecords = grouped[dayKey].orEmpty()
            val dayTimestamp = dayDates[dayKey] ?: return@forEach
            recordsBox.addView(TextView(this).apply {
                text = dayFormat.format(Date(dayTimestamp)).replaceFirstChar { it.uppercase(Locale("tr", "TR")) }
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.rgb(22, 105, 65))
                setPadding(dp(4), dp(12), dp(4), dp(8))
            })

            periods.forEach { period ->
                val r = dayRecords.filter { it.optString("period") == period }
                    .maxByOrNull { it.optLong("date") }
                val fasting = r?.optDouble("glucose_fasting", -1.0)?.takeIf { it > 0 }
                    ?: r?.takeIf { it.optString("meal_state").contains("Açlık") }?.optDouble("glucose", 0.0)?.takeIf { it > 0 }
                val postmeal = r?.optDouble("glucose_postmeal", -1.0)?.takeIf { it > 0 }
                    ?: r?.takeIf { it.optString("meal_state").contains("Tokluk") }?.optDouble("glucose", 0.0)?.takeIf { it > 0 }
                val units = r?.optDouble("units", 0.0)?.takeIf { it > 0 }
                val rowText = buildString {
                    append(period)
                    append("  •  ")
                    append(r?.let { dateFormat.format(Date(it.optLong("date"))) } ?: "Kayıt yok")
                    append("\\nAçlık: ")
                    append(fasting?.let { "$it mg/dL" } ?: "Henüz ölçülmedi")
                    append("\\nTokluk: ")
                    append(postmeal?.let { "$it mg/dL" } ?: "Henüz ölçülmedi")
                    append("\\nİnsülin: ")
                    append(units?.let { "$it ünite" } ?: "Henüz kaydedilmedi")
                    if (r?.optString("insulin_type").orEmpty().isNotBlank()) append(" (").append(r?.optString("insulin_type")).append(")")
                    if (r?.optString("note").orEmpty().isNotBlank()) append("\\nNot: ").append(r?.optString("note"))
                }
                val row = TextView(this).apply {
                    text = rowText
                    textSize = 13f
                    setTextColor(if (r == null) Color.GRAY else Color.rgb(45, 65, 50))
                    setPadding(dp(10), dp(10), dp(10), dp(10))
                    background = android.graphics.drawable.GradientDrawable().apply {
                        setColor(Color.WHITE)
                        cornerRadius = dp(10).toFloat()
                        setStroke(dp(1), Color.rgb(225, 234, 228))
                    }
                }
                recordsBox.addView(row, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) })
            }
        }
    }

        private fun sharePdf() {
        val records = readRecords()
        if (records.length() == 0) {
            Toast.makeText(this, "PDF oluşturmak için önce kayıt ekle.", Toast.LENGTH_LONG).show()
            return
        }
        try {
            val folder = File(cacheDir, "shared_reports").apply { mkdirs() }
            val file = File(folder, "Ahmet_Walk_Diyabet_Takip.pdf")
            val document = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 10f
            }
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(22, 105, 65)
                textSize = 18f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            var pageNumber = 0
            var page: PdfDocument.Page? = null
            var canvas: Canvas? = null
            var y = 0f
            fun newPage() {
                page?.let { document.finishPage(it) }
                pageNumber++
                page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                canvas = page!!.canvas
                canvas!!.drawText("AHMET WALK - DIYABET TAKIP RAPORU", 36f, 42f, titlePaint)
                paint.textSize = 9f
                canvas!!.drawText("Olusturulma: " + dateFormat.format(Date()), 36f, 62f, paint)
                canvas!!.drawText("Kan sekeri birimi: mg/dL  |  Insulin: unite", 36f, 78f, paint)
                canvas!!.drawLine(36f, 90f, 559f, 90f, paint)
                y = 112f
            }
            newPage()
            for (i in 0 until records.length()) {
                val r = records.optJSONObject(i) ?: continue
                val lines = listOf(
                    dateFormat.format(Date(r.optLong("date"))) + "  |  " + r.optString("period"),
                    "Kan sekeri: " + (if (r.optDouble("glucose", 0.0) > 0) r.optDouble("glucose", 0.0).toString() + " mg/dL" else "Yanıt alınmadı") + " (" + r.optString("meal_state") + ")",
                    "Insulin: " + r.optString("insulin_type").ifBlank { "Belirtilmedi" } + "  |  " + (if (r.optDouble("units", 0.0) > 0) r.optDouble("units", 0.0).toString() + " unite" else "Yanıt alınmadı"),
                    if (r.optString("note").isNotBlank()) "Not: " + r.optString("note") else ""
                ).filter { it.isNotBlank() }
                if (y + lines.size * 15f + 18f > pageHeight - 35f) newPage()
                paint.textSize = 10f
                lines.forEach { line ->
                    val safeLine = if (line.length > 90) line.take(87) + "..." else line
                    canvas!!.drawText(safeLine, 38f, y, paint)
                    y += 15f
                }
                canvas!!.drawLine(38f, y + 3f, 557f, y + 3f, paint)
                y += 18f
            }
            page?.let { document.finishPage(it) }
            FileOutputStream(file).use { document.writeTo(it) }
            document.close()
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_SUBJECT, "Diyabet takip kayıtları")
                putExtra(Intent.EXTRA_TEXT, "Diyabet takip kayıtları PDF dosyası ektedir.")
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, "PDF raporunu paylaş"))
        } catch (e: Exception) {
            Toast.makeText(this, "PDF hazırlanamadı: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(13), dp(12), dp(13), dp(12))
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(Color.WHITE)
            cornerRadius = dp(14).toFloat()
            setStroke(dp(1), Color.rgb(225, 234, 228))
        }
    }
    private fun sectionTitle(value: String) = TextView(this).apply {
        text = value
        textSize = 13f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.rgb(22, 105, 65))
        setPadding(0, 0, 0, dp(8))
    }
    private fun edit(hintText: String) = EditText(this).apply {
        hint = hintText
        textSize = 14f
        isSingleLine = true
        setPadding(dp(10), dp(8), dp(10), dp(8))
    }
    private fun spinner(values: List<String>) = Spinner(this).apply {
        adapter = ArrayAdapter(this@DiabetesTrackerActivity, android.R.layout.simple_spinner_dropdown_item, values)
    }
    private fun addField(parent: LinearLayout, label: String, field: android.view.View) {
        parent.addView(TextView(this).apply {
            text = label
            textSize = 12f
            setTextColor(Color.DKGRAY)
            setPadding(0, dp(5), 0, dp(2))
        })
        parent.addView(field, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
