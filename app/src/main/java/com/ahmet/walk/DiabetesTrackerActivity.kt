package com.ahmet.walk

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.ViewGroup
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DiabetesTrackerActivity : Activity() {
    private val periods = listOf("Sabah", "Öğle", "Akşam", "Gece")
    private lateinit var recordsBox: LinearLayout
    private lateinit var chartBox: LinearLayout
    private lateinit var rangeSpinner: Spinner
    private lateinit var glucoseInput: EditText
    private lateinit var unitsInput: EditText
    private lateinit var periodSpinner: Spinner
    private lateinit var mealStateSpinner: Spinner
    private val dateFormat = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("tr", "TR"))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        refresh()
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(20))
            setBackgroundColor(Color.rgb(241, 246, 243))
        }
        root.addView(TextView(this).apply {
            text = "KAN ŞEKERİ VE İNSÜLİN TAKİBİ"
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(22, 105, 65))
        })
        root.addView(TextView(this).apply {
            text = "Açlık, tokluk ve uygulanan insülin kayıtları"
            textSize = 13f
            setTextColor(Color.DKGRAY)
            setPadding(0, dp(4), 0, dp(12))
        })

        val chartCard = card()
        chartCard.addView(title("GRAFİK VE DÖNEMSEL ANALİZ"))
        rangeSpinner = spinner(listOf("Haftalık", "Aylık", "Yıllık"))
        chartCard.addView(rangeSpinner)
        rangeSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) { refreshChart() }
        }
        val legend = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, dp(4)) }
        legend.addView(legendItem("● Açlık", Color.rgb(28, 117, 83)))
        legend.addView(legendItem("● Tokluk", Color.rgb(45, 112, 180)))
        chartCard.addView(legend)
        chartBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        chartCard.addView(chartBox)
        root.addView(chartCard)

        val form = card()
        form.addView(title("YENİ KAYIT"))
        periodSpinner = spinner(periods)
        addField(form, "Günün hangi kontrolü?", periodSpinner)
        glucoseInput = edit("Kan şekeri (mg/dL)")
        glucoseInput.inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
        addField(form, "Kan şekeri değeri", glucoseInput)
        mealStateSpinner = spinner(listOf("Açlık ölçümü", "Tokluk ölçümü"))
        addField(form, "Ölçüm türü", mealStateSpinner)
        unitsInput = edit("Yapılan insülin ünitesi (isteğe bağlı)")
        unitsInput.inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
        addField(form, "Uygulanan insülin (ünite)", unitsInput)
        form.addView(Button(this).apply {
            text = "Kaydı kaydet"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(22, 105, 65))
            setOnClickListener { saveManualRecord() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50)).apply { topMargin = dp(8) })
        form.addView(Button(this).apply {
            text = "🎙 Sesli ölçüm ve insülin kaydı"
            isAllCaps = false
            setOnClickListener { startActivity(android.content.Intent(this@DiabetesTrackerActivity, VoiceDiabetesEntryActivity::class.java)) }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(6) })
        root.addView(form)

        val history = card()
        history.addView(title("KAYIT GEÇMİŞİ"))
        history.addView(TextView(this).apply {
            text = "Her ölçüm ayrı kaydedilir. Aynı günün açlık ve tokluk kayıtları birbirinin üzerine yazılmaz."
            textSize = 12f
            setTextColor(Color.GRAY)
        })
        recordsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        history.addView(recordsBox)
        root.addView(history)
        root.addView(Button(this).apply { text = "Geri dön"; isAllCaps = false; setOnClickListener { finish() } })
        val scroll = ScrollView(this)
        scroll.addView(root)
        setContentView(scroll)
    }

    private fun saveManualRecord() {
        val glucose = glucoseInput.text.toString().trim().replace(',', '.').toDoubleOrNull()
        val unitsText = unitsInput.text.toString().trim()
        val units = if (unitsText.isBlank()) null else unitsText.replace(',', '.').toDoubleOrNull()
        if (glucose == null || glucose !in 20.0..800.0 || (unitsText.isNotBlank() && (units == null || units !in 0.0..300.0))) {
            Toast.makeText(this, "Kan şekeri ve varsa insülin ünitesini kontrol et.", Toast.LENGTH_LONG).show()
            return
        }
        val record = JSONObject().apply {
            put("id", System.currentTimeMillis())
            put("date", System.currentTimeMillis())
            put("period", periodSpinner.selectedItem.toString())
            put("glucose", glucose)
            put("glucose_unit", "mg/dL")
            put("meal_state", mealStateSpinner.selectedItem.toString())
            if (units != null) put("units", units)
            put("source", "manual")
        }
        val all = readRecords().apply { put(record) }
        val saved = getSharedPreferences("AhmetWalk", MODE_PRIVATE).edit().putString("diabetes_records", all.toString()).commit()
        if (saved) {
            glucoseInput.text.clear(); unitsInput.text.clear()
            refresh()
            Toast.makeText(this, "Ölçüm ve varsa insülin kaydedildi.", Toast.LENGTH_SHORT).show()
        } else Toast.makeText(this, "Kayıt kaydedilemedi. Tekrar dene.", Toast.LENGTH_LONG).show()
    }

    private fun readRecords(): JSONArray = try {
        JSONArray(getSharedPreferences("AhmetWalk", MODE_PRIVATE).getString("diabetes_records", "[]"))
    } catch (_: Exception) { JSONArray() }

    private fun refresh() {
        if (!::recordsBox.isInitialized) return
        refreshChart()
        recordsBox.removeAllViews()
        val records = readRecords()
        val sorted = (0 until records.length()).mapNotNull { records.optJSONObject(it) }.sortedByDescending { it.optLong("date") }
        if (sorted.isEmpty()) {
            recordsBox.addView(TextView(this).apply { text = "Henüz kayıt yok."; setTextColor(Color.GRAY); textSize = 14f })
            return
        }
        sorted.take(100).forEach { r ->
            val glucose = r.optDouble("glucose", 0.0)
            val units = if (r.has("units")) r.optDouble("units").toString() + " ünite" else "İnsülin bilgisi girilmedi"
            val row = TextView(this).apply {
                text = dateFormat.format(Date(r.optLong("date"))) + "  •  " + r.optString("period") + "\n" +
                    r.optString("meal_state") + ": " + (if (glucose > 0) "$glucose mg/dL" else "Ölçüm yok") + "\nİnsülin: " + units
                textSize = 13f
                setTextColor(Color.rgb(45, 65, 50))
                setPadding(dp(10), dp(10), dp(10), dp(10))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(Color.WHITE); cornerRadius = dp(10).toFloat(); setStroke(dp(1), Color.rgb(225, 234, 228))
                }
            }
            recordsBox.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(7) })
        }
        val doses = sorted.mapNotNull { if (it.has("units")) it.optDouble("units", -1.0).takeIf { v -> v >= 0 } else null }
        recordsBox.addView(TextView(this).apply {
            text = "Kayıtlı insülin uygulamaları: " + doses.size + "  •  Toplam: " + doses.sum() + " ünite"
            textSize = 12f; setTextColor(Color.DKGRAY); setPadding(0, dp(8), 0, 0)
        })
    }

    private fun refreshChart() {
        if (!::chartBox.isInitialized || !::rangeSpinner.isInitialized) return
        chartBox.removeAllViews()
        val days = when (rangeSpinner.selectedItemPosition) { 1 -> 30; 2 -> 365; else -> 7 }
        chartBox.addView(DiabetesChartView(this, readRecords(), days), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(220)))
        val records = readRecords()
        val cutoff = System.currentTimeMillis() - days * 86400000L
        var fasting = 0; var post = 0; var insulin = 0.0
        val fastingValues = mutableListOf<Double>()
        val postValues = mutableListOf<Double>()
        for (i in 0 until records.length()) {
            val r = records.optJSONObject(i) ?: continue
            if (r.optLong("date") < cutoff) continue
            if (r.optDouble("glucose", 0.0) > 0) {
                if (r.optString("meal_state").contains("Açlık")) { fasting++; fastingValues.add(r.optDouble("glucose")) }
                if (r.optString("meal_state").contains("Tokluk")) { post++; postValues.add(r.optDouble("glucose")) }
            }
            if (r.has("units")) insulin += r.optDouble("units", 0.0)
        }
        fun stats(label: String, values: List<Double>): String {
            if (values.isEmpty()) return label + ": kayıt yok"
            return label + " ort. " + String.format(Locale("tr","TR"), "%.1f", values.average()) +
                " • min " + values.minOrNull() + " • max " + values.maxOrNull() + " mg/dL"
        }
        chartBox.addView(TextView(this).apply {
            text = "Bu dönemde: " + fasting + " açlık • " + post + " tokluk ölçümü\n" +
                stats("Açlık", fastingValues) + "\n" + stats("Tokluk", postValues) +
                "\nKayıtlı insülin toplamı: " + String.format(Locale("tr","TR"), "%.1f", insulin) + " ünite"
            textSize = 12f; setTextColor(Color.DKGRAY); setPadding(0, dp(6), 0, 0)
        })
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(13), dp(12), dp(13), dp(12))
        background = android.graphics.drawable.GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = dp(14).toFloat(); setStroke(dp(1), Color.rgb(225, 234, 228)) }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) }
    }
    private fun title(value: String) = TextView(this).apply { text = value; textSize = 14f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.rgb(22,105,65)); setPadding(0,0,0,dp(8)) }
    private fun edit(hintText: String) = EditText(this).apply { hint = hintText; textSize = 14f; isSingleLine = true; setPadding(dp(10),dp(8),dp(10),dp(8)) }
    private fun spinner(values: List<String>) = Spinner(this).apply { adapter = ArrayAdapter(this@DiabetesTrackerActivity, android.R.layout.simple_spinner_dropdown_item, values) }
    private fun addField(parent: LinearLayout, label: String, field: android.view.View) {
        parent.addView(TextView(this).apply { text = label; textSize = 12f; setTextColor(Color.DKGRAY); setPadding(0,dp(5),0,dp(2)) })
        parent.addView(field, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))
    }
    private fun legendItem(value: String, color: Int) = TextView(this).apply { text = value; textSize = 12f; setTextColor(color); setPadding(0,0,dp(16),0) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
