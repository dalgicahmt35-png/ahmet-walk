package com.ahmet.walk

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class VoiceDiabetesEntryActivity : Activity() {
    private val meals = listOf("Sabah", "Öğle", "Akşam", "Gece")
    private val fields = listOf("fasting", "units", "postmeal")
    private val labels = listOf("Açlık şekeri", "İnsülin", "Tokluk şekeri")
    private val inputs = mutableMapOf<String, EditText>()
    private val handler = Handler()
    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    private var ttsReady = false
    private var activeMeal: String? = null
    private var activeField: String? = null
    private lateinit var status: TextView
    private lateinit var historyBox: LinearLayout
    private val dateFormat = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("tr", "TR"))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        loadTodayValues()
        renderHistory()
        tts = TextToSpeech(this) { result ->
            ttsReady = result == TextToSpeech.SUCCESS
            if (ttsReady) tts?.language = Locale("tr", "TR")
        }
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
            setTypeface(null, 1)
            setTextColor(Color.rgb(22, 105, 65))
        })
        root.addView(TextView(this).apply {
            text = "Her mikrofon kendi öğün ve ölçümünü sorar, yalnızca kendi hücresine kaydeder."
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
        header.addView(TextView(this).apply { text = "ÖĞÜN"; textSize = 10f; gravity = Gravity.CENTER; setTypeface(null, 1) },
            LinearLayout.LayoutParams(dp(48), dp(48)))
        labels.forEach { heading ->
            header.addView(TextView(this).apply {
                text = heading
                textSize = 10f
                gravity = Gravity.CENTER
                setTypeface(null, 1)
                setTextColor(Color.rgb(35, 75, 55))
            }, LinearLayout.LayoutParams(0, dp(48), 1f))
        }
        table.addView(header)

        meals.forEach { meal ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4), 0, dp(4))
            }
            row.addView(TextView(this).apply {
                text = meal
                textSize = 11f
                gravity = Gravity.CENTER
                setTypeface(null, 1)
                setTextColor(Color.rgb(22, 105, 65))
            }, LinearLayout.LayoutParams(dp(48), dp(94)))
            fields.forEachIndexed { index, field ->
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding(dp(2), 0, dp(2), 0)
                }
                val input = EditText(this).apply {
                    hint = "Değer"
                    textSize = 14f
                    gravity = Gravity.CENTER
                    singleLine = true
                    inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                    setPadding(dp(2), dp(4), dp(2), dp(4))
                    contentDescription = "$meal ${labels[index]} değeri"
                }
                inputs[key(meal, field)] = input
                cell.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)))
                cell.addView(Button(this).apply {
                    text = "🎙"
                    textSize = 16f
                    isAllCaps = false
                    contentDescription = "$meal ${labels[index]} sesli kayıt"
                    setPadding(0, 0, 0, 0)
                    setOnClickListener { startCell(meal, field) }
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))
                row.addView(cell, LinearLayout.LayoutParams(0, dp(90), 1f))
            }
            table.addView(row)
            table.addView(View(this).apply { setBackgroundColor(Color.rgb(232, 238, 233)) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        }
        root.addView(table)

        status = TextView(this).apply {
            text = "Bir mikrofon düğmesine basarak ilgili ölçümü kaydedebilirsin."
            textSize = 13f
            setTextColor(Color.rgb(45, 65, 50))
            setPadding(dp(10), dp(12), dp(10), dp(12))
            setBackgroundColor(Color.WHITE)
        }
        root.addView(status, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
        root.addView(Button(this).apply {
            text = "Düzelttiğim değerleri kaydet"
            isAllCaps = false
            setOnClickListener { saveEditedValues() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50)).apply { topMargin = dp(8) })

        val historyCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(12).toFloat()
            }
        }
        historyCard.addView(TextView(this).apply {
            text = "GEÇMİŞ KAYITLAR / SESLİ KAYIT SIRASI"
            textSize = 13f
            setTypeface(null, 1)
            setTextColor(Color.rgb(22, 105, 65))
        })
        historyBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        historyCard.addView(historyBox)
        root.addView(historyCard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })
        root.addView(Button(this).apply {
            text = "Diyabet geçmişine dön"
            isAllCaps = false
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50)).apply { topMargin = dp(10) })
        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun key(meal: String, field: String) = "$meal|$field"

    private fun startCell(meal: String, field: String) {
        activeMeal = meal
        activeField = field
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 81)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "Bu telefonda konuşma tanıma hizmeti bulunamadı."
            return
        }
        val question = when (field) {
            "fasting" -> "Hüseyin, $meal öğünü açlık kan şekerin kaç?"
            "units" -> "Hüseyin, $meal öğününde kaç ünite insülin uyguladın?"
            else -> "Hüseyin, $meal öğünü tokluk kan şekerin kaç?"
        }
        status.text = question
        val listen = { createRecognizer() }
        if (ttsReady) {
            tts?.speak(question, TextToSpeech.QUEUE_FLUSH, null, "cell-question")
            handler.postDelayed(listen, (question.length * 75L + 1000L).coerceAtLeast(2300L))
        } else handler.postDelayed(listen, 500L)
    }

    private fun createRecognizer() {
        if (activeMeal == null || activeField == null) return
        try {
            recognizer?.cancel()
            recognizer?.destroy()
            recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { status.text = "Dinliyorum: $activeMeal – ${label(activeField)}" }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { status.text = "Yanıt çözümleniyor..." }
                override fun onError(error: Int) { status.text = "Ses anlaşılamadı. Aynı mikrofon düğmesine tekrar bas." }
                override fun onResults(results: Bundle?) {
                    val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    acceptAnswer(spoken)
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 5000L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 5000L)
            }
            recognizer?.startListening(intent)
        } catch (e: Exception) {
            status.text = "Sesli kayıt başlatılamadı: ${e.message}"
        }
    }

    private fun acceptAnswer(raw: String) {
        val meal = activeMeal ?: return
        val field = activeField ?: return
        val value = Regex("\\d+(?:[.,]\\d+)?").find(raw)?.value?.replace(',', '.')?.toDoubleOrNull()
        val valid = value != null && if (field == "units") value in 0.0..300.0 else value in 20.0..800.0
        if (!valid) {
            status.text = "Duyduğum: $raw. Sayısal değer anlaşılamadı; aynı hücreden tekrar dene."
            return
        }
        inputs[key(meal, field)]?.setText(fmt(value!!))
        val saved = saveCell(meal, field, value, raw)
        val unit = if (field == "units") " ünite" else " mg/dL"
        val message = "$meal ${label(field)} ${fmt(value)}$unit olarak kaydedildi. Yanlışsa kutuyu düzenleyip düzeltme düğmesine bas."
        status.text = if (saved) message else "Değer anlaşıldı ancak kaydedilemedi. Tekrar dene."
        if (saved && ttsReady) tts?.speak("$meal ${label(field)} ${fmt(value)} olarak kaydedildi.", TextToSpeech.QUEUE_FLUSH, null, "cell-saved")
        if (saved) renderHistory()
        activeMeal = null
        activeField = null
    }

    private fun saveCell(meal: String, field: String, value: Double, spoken: String): Boolean {
        val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
        val all = try { JSONArray(prefs.getString("diabetes_records", "[]")) } catch (_: Exception) { JSONArray() }
        val now = System.currentTimeMillis()
        val dayStart = java.util.Calendar.getInstance().apply {
            timeInMillis = now
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        var target: JSONObject? = null
        for (i in 0 until all.length()) {
            val item = all.optJSONObject(i) ?: continue
            val date = item.optLong("date")
            if (date >= dayStart && date < dayStart + 86400000L && item.optString("period") == meal) {
                target = item
                break
            }
        }
        if (target == null) {
            target = JSONObject().apply {
                put("id", now); put("date", now); put("period", meal)
                put("glucose", 0.0); put("glucose_fasting", 0.0); put("glucose_postmeal", 0.0)
                put("units", 0.0); put("glucose_unit", "mg/dL")
                put("insulin_type", "Sesli kayıt"); put("source", "voice_cells")
            }
            all.put(target)
        }
        target.put("id", now)
        target.put("date", now)
        target.put("source", "voice_cells")
        when (field) {
            "fasting" -> { target.put("glucose", value); target.put("glucose_fasting", value); target.put("meal_state", "Açlık ölçümü") }
            "postmeal" -> target.put("glucose_postmeal", value)
            "units" -> target.put("units", value)
        }
        val history = try { JSONArray(prefs.getString("voice_diabetes_history", "[]")) } catch (_: Exception) { JSONArray() }
        history.put(JSONObject().apply {
            put("timestamp", now); put("meal", meal); put("field", field)
            put("label", label(field)); put("value", value)
            put("unit", if (field == "units") "ünite" else "mg/dL")
            put("spoken", spoken)
        })
        return prefs.edit().putString("diabetes_records", all.toString())
            .putString("voice_diabetes_history", history.toString()).commit()
    }

    private fun saveEditedValues() {
        var saved = 0
        for (meal in meals) for (field in fields) {
            val raw = inputs[key(meal, field)]?.text?.toString()?.trim().orEmpty()
            if (raw.isBlank()) continue
            val value = raw.replace(',', '.').toDoubleOrNull() ?: continue
            val valid = if (field == "units") value in 0.0..300.0 else value in 20.0..800.0
            if (valid && saveCell(meal, field, value, "Elle düzeltildi")) saved++
        }
        renderHistory()
        Toast.makeText(this, if (saved > 0) "$saved alan kaydedildi." else "Kaydedilecek geçerli değer yok.", Toast.LENGTH_LONG).show()
    }

    private fun loadTodayValues() {
        val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
        val all = try { JSONArray(prefs.getString("diabetes_records", "[]")) } catch (_: Exception) { JSONArray() }
        val now = System.currentTimeMillis()
        val dayStart = java.util.Calendar.getInstance().apply {
            timeInMillis = now
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        for (i in 0 until all.length()) {
            val r = all.optJSONObject(i) ?: continue
            val date = r.optLong("date")
            if (date < dayStart || date >= dayStart + 86400000L) continue
            val meal = r.optString("period")
            if (meal !in meals) continue
            val fasting = r.optDouble("glucose_fasting", -1.0).takeIf { it > 0 }
                ?: r.optDouble("glucose", 0.0).takeIf { it > 0 && r.optString("meal_state").contains("Açlık") }
            val postmeal = r.optDouble("glucose_postmeal", -1.0).takeIf { it > 0 }
                ?: r.optDouble("glucose", 0.0).takeIf { it > 0 && r.optString("meal_state").contains("Tokluk") }
            fasting?.let { inputs[key(meal, "fasting")]?.setText(fmt(it)) }
            postmeal?.let { inputs[key(meal, "postmeal")]?.setText(fmt(it)) }
            r.optDouble("units", 0.0).takeIf { it > 0 }?.let { inputs[key(meal, "units")]?.setText(fmt(it)) }
        }
    }

    private fun renderHistory() {
        if (!::historyBox.isInitialized) return
        historyBox.removeAllViews()
        val history = try { JSONArray(getSharedPreferences("AhmetWalk", MODE_PRIVATE).getString("voice_diabetes_history", "[]")) } catch (_: Exception) { JSONArray() }
        if (history.length() == 0) {
            historyBox.addView(TextView(this).apply { text = "Henüz sesli kayıt yok."; textSize = 12f; setTextColor(Color.GRAY); setPadding(0, dp(8), 0, 0) })
            return
        }
        val first = (history.length() - 20).coerceAtLeast(0)
        for (i in history.length() - 1 downTo first) {
            val item = history.optJSONObject(i) ?: continue
            historyBox.addView(TextView(this).apply {
                text = "${dateFormat.format(Date(item.optLong("timestamp")))} • ${item.optString("meal")} – ${item.optString("label")}: ${fmt(item.optDouble("value"))} ${item.optString("unit")}"
                textSize = 12f
                setTextColor(Color.rgb(50, 65, 55))
                setPadding(0, dp(7), 0, dp(7))
            })
        }
    }

    private fun label(field: String?) = when (field) {
        "fasting" -> "açlık şekeri"
        "units" -> "insülin miktarı"
        "postmeal" -> "tokluk şekeri"
        else -> "ölçüm"
    }
    private fun fmt(value: Double) = if (value % 1.0 == 0.0) value.toInt().toString() else value.toString()

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 81 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            val meal = activeMeal
            val field = activeField
            if (meal != null && field != null) startCell(meal, field)
        } else if (requestCode == 81) status.text = "Mikrofon izni verilmedi."
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        try { recognizer?.cancel(); recognizer?.destroy() } catch (_: Exception) {}
        tts?.stop(); tts?.shutdown()
        super.onDestroy()
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
