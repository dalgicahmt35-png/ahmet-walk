package com.ahmet.walk

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

class ScheduledDiabetesActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    private var ttsReady = false
    private lateinit var status: TextView
    private val questions = mutableListOf<Pair<String, String>>()
    private var current: Pair<String, String>? = null
    private val answers = mutableMapOf<String, MutableMap<String, String>>()
    private var started = false
    private var savedMeals = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val period = intent.getStringExtra("period") ?: "Sabah"
        val finalCheck = intent.getBooleanExtra("final_check", false)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 42, 36, 30)
            setBackgroundColor(Color.rgb(241, 246, 243))
        }
        root.addView(TextView(this).apply {
            text = if (finalCheck) "GÜN SONU DİYABET KONTROLÜ" else "$period DİYABET KAYDI"
            textSize = 22f
            setTextColor(Color.rgb(22, 105, 65))
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        status = TextView(this).apply {
            text = if (finalCheck) "Dört öğünün kayıtlarını sesli olarak kontrol edelim." else "$period ölçüm ve insülin bilgilerini sesli kaydedelim."
            textSize = 17f
            setTextColor(Color.DKGRAY)
            setPadding(0, 24, 0, 24)
        }
        root.addView(status)
        root.addView(Button(this).apply {
            text = "Sesli kaydı başlat"
            isAllCaps = false
            setOnClickListener { beginVoiceFlow(finalCheck, period) }
        })
        root.addView(Button(this).apply {
            text = "Diyabet takip geçmişine dön"
            isAllCaps = false
            setOnClickListener { startActivity(Intent(this@ScheduledDiabetesActivity, DiabetesTrackerActivity::class.java)); finish() }
        })
        setContentView(root)
        tts = TextToSpeech(this) { result ->
            ttsReady = result == TextToSpeech.SUCCESS
            if (ttsReady) tts?.language = Locale("tr", "TR")
        }
    }

    private fun beginVoiceFlow(finalCheck: Boolean, period: String) {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 71)
            return
        }
        if (!OfflineSpeechEngine.isInstalled(this)) {
            status.text = "Önce çevrimdışı hazırlık ekranından Türkçe ses modelini indirin."
            startActivity(Intent(this, OfflineSetupActivity::class.java))
            return
        }
        questions.clear()
        val selected = if (finalCheck) listOf("Sabah", "Öğle", "Akşam", "Gece") else listOf(period)
        selected.forEach { meal ->
            questions.add(meal to "glucose")
            questions.add(meal to "units")
        }
        answers.clear()
        savedMeals = 0
        selected.forEach { answers[it] = mutableMapOf() }
        started = true
        OfflineSpeechEngine.initialize(this, {
            askNext()
        }, { message ->
            started = false
            status.text = message
            startActivity(Intent(this, OfflineSetupActivity::class.java))
        })
    }

    private fun askNext() {
        if (questions.isEmpty()) {
            current = null
            started = false
            status.text = if (savedMeals == 0) "Kontrol bitti ancak kayıt doğrulanamadı. Lütfen geçmişi kontrol et." else "Kontrol tamamlandı. $savedMeals öğün kaydı telefona kaydedildi."
            speak(if (savedMeals == 0) "Kontrol bitti ancak kayıt doğrulanamadı. Lütfen geçmişi kontrol et." else "$savedMeals öğün kaydı telefona kaydettim.")
            return
        }
        current = questions.removeAt(0)
        val (meal, field) = current!!
        val question = if (field == "glucose") {
            "Hüseyin, $meal öğününde insülin öncesi kan şekerin kaç çıktı? Ölçmediysen ölçmedim diyebilirsin."
        } else {
            "$meal için kaç ünite insülin uyguladın? Uygulamadıysan veya hatırlamıyorsan söyle."
        }
        status.text = question
        speak(question) { handler.postDelayed({ listen() }, 700) }
    }

    private fun speak(message: String, after: (() -> Unit)? = null) {
        if (ttsReady) {
            tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "diabetes-prompt")
            if (after != null) handler.postDelayed(after, (message.length * 75L + 1300L).coerceAtLeast(3000L))
        } else if (after != null) handler.postDelayed(after, 1200)
    }

    private fun listen() {
        if (!started || current == null) return
        OfflineSpeechEngine.listen(this, { answer ->
            acceptAnswer(answer)
        }, { message ->
            status.text = message
            if (started && current != null) handler.postDelayed({ listen() }, 1400L)
        })
    }

    private fun acceptAnswer(raw: String) {
        val pair = current ?: return
        val (meal, field) = pair
        if (raw.isBlank()) {
            speak("Yanıtı anlayamadım. Lütfen tekrar söyle.") { listen() }
            return
        }
        answers[meal]?.set(field, raw.trim())
        if (field == "units" && saveMeal(meal)) savedMeals++
        speak("Not ettim.") { askNext() }
    }

    private fun saveMeal(meal: String): Boolean {
        val values = answers[meal] ?: return false
        val glucoseText = values["glucose"].orEmpty()
        val unitsText = values["units"].orEmpty()
        val glucose = firstNumber(glucoseText)
        val units = firstNumber(unitsText)
        val noteParts = mutableListOf("Sesli kayıt")
        if (glucose == null) noteParts.add("Kan şekeri yanıtı: $glucoseText")
        if (units == null) noteParts.add("İnsülin yanıtı: $unitsText")
        val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
        val all = try { JSONArray(prefs.getString("diabetes_records", "[]")) } catch (_: Exception) { JSONArray() }
        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val kept = JSONArray()
        for (i in 0 until all.length()) {
            val old = all.optJSONObject(i) ?: continue
            val oldDate = old.optLong("date")
            val sameDay = oldDate >= today && oldDate < today + 24L * 60L * 60L * 1000L
            if (!(sameDay && old.optString("period") == meal)) kept.put(old)
        }
        kept.put(JSONObject().apply {
            put("id", System.currentTimeMillis())
            put("date", System.currentTimeMillis())
            put("period", meal)
            put("glucose", glucose ?: 0.0)
            put("glucose_unit", "mg/dL")
            put("meal_state", "Açlık ölçümü")
            put("insulin_type", "Sesli kayıt")
            put("units", units ?: 0.0)
            put("note", noteParts.joinToString(" | "))
            put("source", "voice")
        })
        val recordId = System.currentTimeMillis()
        val last = kept.optJSONObject(kept.length() - 1)
        last?.put("id", recordId)
        last?.put("date", recordId)
        val committed = prefs.edit().putString("diabetes_records", kept.toString()).commit()
        if (!committed) return false
        val check = try { JSONArray(prefs.getString("diabetes_records", "[]")) } catch (_: Exception) { JSONArray() }
        for (i in 0 until check.length()) {
            val saved = check.optJSONObject(i) ?: continue
            if (saved.optLong("id") == recordId && saved.optString("period") == meal) return true
        }
        return false
    }

    private fun firstNumber(value: String): Double? {
        val match = Regex("\\d+(?:[.,]\\d+)?").find(value) ?: return null
        return match.value.replace(',', '.').toDoubleOrNull()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 71 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            beginVoiceFlow(intent.getBooleanExtra("final_check", false), intent.getStringExtra("period") ?: "Sabah")
        } else if (requestCode == 71) {
            status.text = "Mikrofon izni verilmedi. Sesli kayıt başlatılamadı."
        }
    }

    override fun onDestroy() {
        started = false
        handler.removeCallbacksAndMessages(null)
        try { recognizer?.cancel(); recognizer?.destroy() } catch (_: Exception) {}
        OfflineSpeechEngine.stop()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
