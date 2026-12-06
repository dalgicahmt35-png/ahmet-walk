package com.ahmet.walk

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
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
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

class ScheduledDiabetesActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    private var ttsReady = false
    private lateinit var status: TextView
    private lateinit var period: String
    private var step = 0
    private var started = false
    private var glucose: Double? = null
    private var mealState: String? = null
    private var insulinUnits: Double? = null
    private var insulinStatus = "not_recorded"
    private val prompts = listOf("glucose", "state", "units", "confirm")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        period = intent.getStringExtra("period") ?: "Sabah"
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 42, 36, 30)
            setBackgroundColor(Color.rgb(241, 246, 243))
        }
        root.addView(TextView(this).apply {
            text = "$period KAN ŞEKERİ KONTROLÜ"
            textSize = 22f
            setTextColor(Color.rgb(22, 105, 65))
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        status = TextView(this).apply {
            text = "Sesli kayıt başlatıldığında kan şekerini, açlık/tokluk durumunu ve insülin ünitesini tek tek soracağım. Kaydetmeden önce senden onay alacağım."
            textSize = 17f
            setTextColor(Color.DKGRAY)
            setPadding(0, 24, 0, 24)
        }
        root.addView(status)
        root.addView(Button(this).apply {
            text = "Sesli kontrolü başlat"
            isAllCaps = false
            setOnClickListener { beginVoiceFlow() }
        })
        root.addView(Button(this).apply {
            text = "Diyabet grafik ve geçmişine dön"
            isAllCaps = false
            setOnClickListener { startActivity(Intent(this@ScheduledDiabetesActivity, DiabetesTrackerActivity::class.java)); finish() }
        })
        setContentView(root)
        tts = TextToSpeech(this) { result ->
            ttsReady = result == TextToSpeech.SUCCESS
            if (ttsReady) tts?.language = Locale("tr", "TR")
        }
    }

    private fun beginVoiceFlow() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 71)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "Bu telefonda konuşma tanıma hizmeti bulunamadı."
            return
        }
        glucose = null; mealState = null; insulinUnits = null; insulinStatus = "not_recorded"; step = 0
        try {
            recognizer?.destroy()
            recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { status.text = "Hüseyin Amca, seni dinliyorum..." }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) { if (started) handler.postDelayed({ listen() }, 900) }
                override fun onResults(results: Bundle?) {
                    val answer = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    acceptAnswer(answer)
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            started = true
            askCurrent()
        } catch (e: Exception) {
            status.text = "Sesli kayıt başlatılamadı: " + e.message
            started = false
        }
    }

    private fun askCurrent() {
        if (!started) return
        val prompt = when (prompts.getOrNull(step)) {
            "glucose" -> "Hüseyin Amca, $period kan şekeri ölçümün kaç çıktı? Ölçmediysen ölçmedim diyebilirsin."
            "state" -> "Bu ölçümü aç karnına mı, yemek sonrası mı yaptın? Açlık veya tokluk diye cevap ver."
            "units" -> "Kaç ünite insülin yaptın? Yapmadıysan yapmadım, hatırlamıyorsan hatırlamıyorum diyebilirsin."
            "confirm" -> "Şöyle kaydedeceğim: kan şekerin $glucose, $mealState, insülin: " +
                (when (insulinStatus) { "not_taken" -> "yapılmadı"; "not_recorded" -> "bilinmiyor"; else -> "$insulinUnits ünite" }) +
                ". Doğruysa evet, yanlışsa hayır de."
            else -> return
        }
        status.text = prompt
        speak(prompt) { listen() }
    }

    private fun speak(message: String, after: (() -> Unit)? = null) {
        if (ttsReady) {
            tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "diabetes-prompt")
            if (after != null) handler.postDelayed(after, (message.length * 70L + 1100L).coerceAtLeast(2600L))
        } else if (after != null) handler.postDelayed(after, 1000L)
    }

    private fun listen() {
        if (!started) return
        val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        try { recognizer?.startListening(speechIntent) } catch (_: Exception) { handler.postDelayed({ listen() }, 900) }
    }

    private fun acceptAnswer(raw: String) {
        val answer = raw.trim().lowercase(Locale("tr", "TR"))
        if (answer.isBlank()) { repeatQuestion(); return }
        when (prompts.getOrNull(step)) {
            "glucose" -> {
                if (answer.contains("ölçmedim") || answer.contains("olcmedim")) {
                    finishWithoutSave("Bu kontrol için ölçüm yapılmadı. Kayıt oluşturmadım.")
                    return
                }
                val value = firstNumber(answer)
                if (value == null || value !in 20.0..800.0) { repeatQuestion("Kan şekeri değerini rakamla söyleyebilir misin?"); return }
                glucose = value
            }
            "state" -> {
                mealState = when {
                    answer.contains("aç") || answer == "ac" || answer.contains("açlık") -> "Açlık ölçümü"
                    answer.contains("tok") || answer.contains("yemek sonrası") -> "Tokluk ölçümü"
                    else -> null
                }
                if (mealState == null) { repeatQuestion("Açlık mı, tokluk mu? Lütfen birini söyle."); return }
            }
            "units" -> {
                when {
                    answer.contains("yapmadım") || answer.contains("yapmadim") || answer.contains("uygulamadım") -> { insulinStatus = "not_taken"; insulinUnits = 0.0 }
                    answer.contains("hatırlamıyorum") || answer.contains("bilmiyorum") -> { insulinStatus = "not_recorded"; insulinUnits = null }
                    else -> {
                        val value = firstNumber(answer)
                        if (value == null || value !in 0.0..300.0) { repeatQuestion("İnsülin ünitesini sayı olarak söyle. Yapmadıysan yapmadım diyebilirsin."); return }
                        insulinUnits = value; insulinStatus = "recorded"
                    }
                }
            }
            "confirm" -> {
                if (answer.contains("evet") || answer.contains("doğru") || answer.contains("dogru") || answer.contains("onay")) {
                    if (saveRecord()) {
                        started = false
                        status.text = "Kayıt başarıyla kaydedildi. Grafik ve geçmiş ekranından inceleyebilirsin."
                        speak("Kaydını oluşturdum. Geçmiş ekranında görebilirsin.")
                    } else finishWithoutSave("Kayıt telefona yazılamadı. Lütfen tekrar dene.")
                    return
                }
                if (answer.contains("hayır") || answer.contains("hayir") || answer.contains("yanlış") || answer.contains("yanlis")) {
                    glucose = null; mealState = null; insulinUnits = null; insulinStatus = "not_recorded"; step = 0
                    speak("Peki, bilgileri yeniden alalım.") { askCurrent() }
                    return
                }
                repeatQuestion("Kaydetmem için evet, yeniden başlamak için hayır de.")
                return
            }
        }
        step++
        askCurrent()
    }

    private fun repeatQuestion(message: String? = null) {
        val current = message ?: "Yanıtını anlayamadım. Lütfen tekrar söyle."
        status.text = current
        speak(current) { listen() }
    }

    private fun firstNumber(value: String): Double? {
        val match = Regex("\\d+(?:[.,]\\d+)?").find(value) ?: return null
        return match.value.replace(',', '.').toDoubleOrNull()
    }

    private fun saveRecord(): Boolean {
        val glucoseValue = glucose ?: return false
        val state = mealState ?: return false
        val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
        val all = try { JSONArray(prefs.getString("diabetes_records", "[]")) } catch (_: Exception) { JSONArray() }
        val id = System.currentTimeMillis()
        all.put(JSONObject().apply {
            put("id", id)
            put("date", id)
            put("period", period)
            put("glucose", glucoseValue)
            put("glucose_unit", "mg/dL")
            put("meal_state", state)
            if (insulinUnits != null) put("units", insulinUnits!!)
            put("insulin_status", insulinStatus)
            put("source", "scheduled_voice")
        })
        return prefs.edit().putString("diabetes_records", all.toString()).commit()
    }

    private fun finishWithoutSave(message: String) {
        started = false
        status.text = message
        speak(message)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 71 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) beginVoiceFlow()
        else if (requestCode == 71) status.text = "Mikrofon izni verilmedi. Sesli kayıt başlatılamadı."
    }

    override fun onDestroy() {
        started = false
        handler.removeCallbacksAndMessages(null)
        try { recognizer?.cancel(); recognizer?.destroy() } catch (_: Exception) {}
        tts?.stop(); tts?.shutdown()
        super.onDestroy()
    }
}
