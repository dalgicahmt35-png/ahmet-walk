package com.ahmet.walk

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class VoiceDiabetesEntryActivity : Activity() {
    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    private var ttsReady = false
    private lateinit var transcript: TextView
    private lateinit var summary: TextView
    private val parsed = mutableMapOf<String, MutableMap<String, Double>>()
    private val meals = listOf("Sabah", "Öğle", "Akşam", "Gece")
    private val states = listOf("Aç", "Tok")
    private var pendingSave = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(24))
            setBackgroundColor(Color.rgb(241, 246, 243))
        }
        root.addView(TextView(this).apply {
            text = "SESLİ DİYABET KAYDI"
            textSize = 22f
            setTextColor(Color.rgb(22, 105, 65))
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "Örnek: Bugün sabah aç şekerim 120, sabah tok 230, 12 ünite insülin. Öğlen aç 240, akşam aç 180, gece aç 230."
            textSize = 14f
            setTextColor(Color.DKGRAY)
            setPadding(0, dp(10), 0, dp(12))
        })
        transcript = TextView(this).apply {
            text = "Konuşmanı dinlemeye hazırım."
            textSize = 15f
            setTextColor(Color.DKGRAY)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(Color.WHITE)
        }
        root.addView(transcript)
        root.addView(Button(this).apply {
            text = "🎙 Konuşmaya başla"
            isAllCaps = false
            setOnClickListener { startListening() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(54)).apply { topMargin = dp(12) })
        summary = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.rgb(35, 65, 45))
            setPadding(0, dp(14), 0, dp(12))
        }
        root.addView(summary)
        root.addView(Button(this).apply {
            text = "Doğru, kayıtları kaydet"
            isAllCaps = false
            setOnClickListener { confirmAndSave() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)))
        root.addView(Button(this).apply {
            text = "Tekrar konuş"
            isAllCaps = false
            setOnClickListener { startListening() }
        })
        root.addView(Button(this).apply {
            text = "Diyabet geçmişine dön"
            isAllCaps = false
            setOnClickListener { finish() }
        })
        setContentView(ScrollView(this).apply { addView(root) })
        tts = TextToSpeech(this) { result ->
            ttsReady = result == TextToSpeech.SUCCESS
            if (ttsReady) tts?.language = Locale("tr", "TR")
        }
        renderSummary()
    }

    private fun startListening() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 81)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            transcript.text = "Bu telefonda konuşma tanıma hizmeti bulunamadı."
            return
        }
        try {
            recognizer?.destroy()
            recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { transcript.text = "Dinliyorum..." }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { transcript.text = "Konuşman çözümleniyor..." }
                override fun onError(error: Int) { transcript.text = "Ses anlaşılamadı. Tekrar konuşabilirsin." }
                override fun onResults(results: Bundle?) {
                    val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    transcript.text = "Duyduğum: $spoken"
                    parseSpeech(spoken)
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            recognizer?.startListening(intent)
        } catch (e: Exception) {
            transcript.text = "Sesli kayıt açılamadı: ${e.message}"
        }
    }

    private fun parseSpeech(raw: String) {
        val text = raw.lowercase(Locale("tr", "TR"))
            .replace("öğlen", "oglen").replace("öğle", "oglen")
            .replace("akşam", "aksam").replace("şekerim", "sekerim")
        var found = 0
        val mealPattern = "(sabah|oglen|aksam|gece)"
        val statePattern = "(ac(?: karnina)?|tok(?: karina)?)"
        val numberPattern = "(\\d+(?:[.,]\\d+)?)"
        val glucoseRegex = Regex("$mealPattern\\s+$statePattern(?:\\s+(?:karnina )?(?:kan )?seker(?:im)?|\\s+kan sekeri)?\\s*(?:degerim|degeri|cikti|olctum|olcum)?\\s*(?:de)?\\s*$numberPattern")
        glucoseRegex.findAll(text).forEach { m ->
            val meal = normalizeMeal(m.groupValues[1])
            val state = m.groupValues[2]
            val value = m.groupValues[3].replace(',', '.').toDoubleOrNull()
            if (value != null && value in 20.0..800.0) {
                parsed.getOrPut(meal) { mutableMapOf() }[if (state.startsWith("ac")) "fasting" else "postmeal"] = value
                found++
            }
        }
        // Also accept compact phrases such as "sabah aç 120, tok 230".
        val compact = Regex("$mealPattern\\s+ac\\s+$numberPattern(?:\\s*[,;]\\s*tok\\s+$numberPattern)?")
        compact.findAll(text).forEach { m ->
            val meal = normalizeMeal(m.groupValues[1])
            m.groupValues[2].replace(',', '.').toDoubleOrNull()?.let { if (it in 20.0..800.0) { parsed.getOrPut(meal) { mutableMapOf() }["fasting"] = it; found++ } }
            m.groupValues.getOrNull(3)?.takeIf { it.isNotBlank() }?.replace(',', '.')?.toDoubleOrNull()?.let { if (it in 20.0..800.0) { parsed.getOrPut(meal) { mutableMapOf() }["postmeal"] = it; found++ } }
        }
        // Insulin is captured by meal, e.g. "sabah 12 ünite insülin".
        val insulinRegex = Regex("$mealPattern[^.!?]*?(\\d+(?:[.,]\\d+)?)\\s*(?:unite|unit|u|vurdum|yaptim)\\s*(?:insulin)?")
        insulinRegex.findAll(text).forEach { m ->
            val value = m.groupValues[2].replace(',', '.').toDoubleOrNull()
            if (value != null && value in 0.0..300.0) {
                parsed.getOrPut(normalizeMeal(m.groupValues[1])) { mutableMapOf() }["units"] = value
                found++
            }
        }
        // Common spoken order: "sabah ... 12 ünite insülin" even if glucose phrase precedes it.
        if (found == 0) {
            transcript.append("\nHenüz tanınan ölçüm bulunamadı. Öğün adı, aç/tok bilgisi ve sayıyı birlikte söyle.")
        } else {
            pendingSave = true
            renderSummary()
            val confirmation = "Şöyle anladım. ${summary.text}. Doğruysa kayıt düğmesine bas; yanlışsa tekrar konuş."
            transcript.append("\n\nLütfen değerleri kontrol et.")
            if (ttsReady) tts?.speak(confirmation, TextToSpeech.QUEUE_FLUSH, null, "confirm-values")
        }
    }

    private fun normalizeMeal(value: String) = when (value) {
        "oglen" -> "Öğle"
        "aksam" -> "Akşam"
        else -> value.replaceFirstChar { it.uppercase(Locale("tr", "TR")) }
    }

    private fun renderSummary() {
        val lines = mutableListOf<String>()
        meals.forEach { meal ->
            val v = parsed[meal]
            lines.add("$meal: Açlık ${v?.get("fasting")?.let { fmt(it) } ?: "eksik"} mg/dL | Tokluk ${v?.get("postmeal")?.let { fmt(it) } ?: "eksik"} mg/dL | İnsülin ${v?.get("units")?.let { fmt(it) } ?: "eksik"} ünite")
        }
        summary.text = lines.joinToString("\n")
    }

    private fun fmt(v: Double) = if (v % 1.0 == 0.0) v.toInt().toString() else v.toString()

    private fun confirmAndSave() {
        if (!pendingSave || parsed.isEmpty()) {
            Toast.makeText(this, "Önce ölçüm ve insülin bilgilerini sesli söyle.", Toast.LENGTH_LONG).show()
            return
        }
        val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
        val all = try { JSONArray(prefs.getString("diabetes_records", "[]")) } catch (_: Exception) { JSONArray() }
        val now = System.currentTimeMillis()
        val dayStart = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val kept = JSONArray()
        for (i in 0 until all.length()) {
            val old = all.optJSONObject(i) ?: continue
            val date = old.optLong("date")
            if (!(date >= dayStart && date < dayStart + 86400000L && old.optString("source") == "voice_freeform")) kept.put(old)
        }
        parsed.forEach { (meal, values) ->
            kept.put(JSONObject().apply {
                put("id", now + kept.length())
                put("date", now)
                put("period", meal)
                put("glucose", values["fasting"] ?: 0.0)
                put("glucose_fasting", values["fasting"] ?: 0.0)
                put("glucose_postmeal", values["postmeal"] ?: 0.0)
                put("glucose_unit", "mg/dL")
                put("meal_state", "Açlık ve tokluk")
                put("insulin_type", "Kullanıcının sesli beyanı")
                put("units", values["units"] ?: 0.0)
                put("note", "Serbest konuşmayla kaydedildi. Açlık, tokluk ve insülin değerleri ayrı alanlarda tutulur.")
                put("source", "voice_freeform")
            })
        }
        val success = prefs.edit().putString("diabetes_records", kept.toString()).commit()
        if (success) {
            pendingSave = false
            Toast.makeText(this, "Sesli kayıtlar kaydedildi.", Toast.LENGTH_LONG).show()
            if (ttsReady) tts?.speak("Söylediğin kayıtları kaydettim.", TextToSpeech.QUEUE_FLUSH, null, "saved")
            finish()
        } else {
            Toast.makeText(this, "Kayıt telefona yazılamadı. Tekrar dene.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 81 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) startListening()
    }

    override fun onDestroy() {
        try { recognizer?.cancel(); recognizer?.destroy() } catch (_: Exception) {}
        tts?.stop(); tts?.shutdown()
        super.onDestroy()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
