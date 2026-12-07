package com.hanifeteyze.telefon

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.speech.tts.TextToSpeech
import java.text.Normalizer
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private var speech: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private lateinit var status: TextView
    private var greetingDone = false
    private var callActive = false
    private var previousCallState = TelephonyManager.CALL_STATE_IDLE
    private val needed = arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF173B68.toInt()
        window.navigationBarColor = 0xFF173B68.toInt()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(26, 30, 26, 30); setBackgroundColor(0xFFF4F7FB.toInt()) }
        root.addView(TextView(this).apply { text = "☎"; textSize = 82f; gravity = Gravity.CENTER; setTextColor(0xFF173B68.toInt()) }, LinearLayout.LayoutParams(-1, -2))
        status = TextView(this).apply { text = "Hanife Teyze Telefon"; textSize = 26f; gravity = Gravity.CENTER; setTextColor(0xFF173B68.toInt()); setPadding(4, 22, 4, 42) }
        root.addView(status, LinearLayout.LayoutParams(-1, -2))
        root.addView(Button(this).apply {
            text = "UYGULAMAYI KAPAT"; textSize = 21f; isAllCaps = false; setTextColor(-1); setBackgroundColor(0xFFC62828.toInt())
            setOnClickListener { stopAssistant(); finish() }
        }, LinearLayout.LayoutParams(-1, 100))
        setContentView(root)
        tts = TextToSpeech(this, this)
        if (needed.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) { watchCalls(); begin() } else requestPermissions(needed, 71)
    }

    override fun onInit(result: Int) {
        if (result == TextToSpeech.SUCCESS) { val languageResult = tts?.setLanguage(Locale("tr", "TR")); if (languageResult == TextToSpeech.LANG_MISSING_DATA || languageResult == TextToSpeech.LANG_NOT_SUPPORTED) status.text = "Türkçe ses paketi telefonda bulunamadı." }
    }

    private fun say(message: String, then: (() -> Unit)? = null) {
        status.text = message
        tts?.language = Locale("tr", "TR")
        tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "hanife_speech")
        if (then != null) status.postDelayed({ if (!isFinishing && !callActive) then() }, 2100L + message.length * 45L)
    }

    private fun begin() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            say("Hanife Teyzem, bu telefonda ses tanıma hizmeti bulunamadı.")
            return
        }
        if (speech == null) speech = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { status.text = "Dinliyorum..." }
                override fun onBeginningOfSpeech() { status.text = "Sizi dinliyorum..." }
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) { if (!callActive) { if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) status.postDelayed({ listen() }, 900) else if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) say("Mikrofon izni gerekli. Lütfen uygulama izinlerini kontrol edin.") else askAgain() } }
                override fun onResults(results: Bundle?) { handleName(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()) }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
        if (!greetingDone) { greetingDone = true; say("Hanife Teyzem, kimi aramak istiyorsun?") { listen() } } else listen()
    }

    private fun listen() {
        if (isFinishing || callActive || needed.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "tr-TR")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
        }
        try { speech?.startListening(intent) } catch (_: Exception) { askAgain() }
    }

    private fun askAgain() {
        if (!callActive) say("Hanife Teyzem, seni anlayamadım. Tekrar eder misin lütfen.") { listen() }
    }

    private fun handleName(raw: String) {
        val spoken = normalize(raw.replace(Regex("(?i)\\b(ara|arar misin|telefon et|beni ara|aramak istiyorum)\\b"), " "))
        if (spoken.isBlank()) { askAgain(); return }
        val candidates = readContacts().filter { normalize(it.first).contains(spoken) || spoken.contains(normalize(it.first)) }
        val exact = candidates.firstOrNull { normalize(it.first) == spoken }
        val selected = exact ?: candidates.singleOrNull()
        if (selected == null) { askAgain(); return }
        say("Tamam Hanife Teyzem, hemen arıyorum.")
        callActive = true
        speech?.stopListening()
        status.postDelayed({
            try {
                if (checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED)
                    startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(selected.second))))
                else { callActive = false; askAgain() }
            } catch (_: Exception) { callActive = false; askAgain() }
        }, 1500)
    }

    private fun readContacts(): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return result
        contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use { c ->
            val nameCol = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val phoneCol = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (c.moveToNext()) {
                val name = c.getString(nameCol).orEmpty()
                val phone = c.getString(phoneCol).orEmpty()
                if (name.isNotBlank() && phone.isNotBlank()) result.add(name to phone)
            }
        }
        return result
    }

    private fun normalize(value: String): String {
        val tr = value.lowercase(Locale("tr", "TR")).replace("ı", "i").replace("ş", "s").replace("ğ", "g").replace("ü", "u").replace("ö", "o").replace("ç", "c")
        return Normalizer.normalize(tr, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
    }

    @Suppress("DEPRECATION")
    private fun watchCalls() {
        val manager = getSystemService(TELEPHONY_SERVICE) as TelephonyManager
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
            manager.listen(object : PhoneStateListener() {
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    if (callActive && previousCallState != TelephonyManager.CALL_STATE_IDLE && state == TelephonyManager.CALL_STATE_IDLE) {
                        callActive = false
                        say("Hanife Teyzem, görüşmeniz bitti. Uygulamayı kırmızı düğmeden kapatabilirsiniz.")
                    }
                    if (state == TelephonyManager.CALL_STATE_OFFHOOK) callActive = true
                    previousCallState = state
                }
            }, PhoneStateListener.LISTEN_CALL_STATE)
        }
    }

    private fun stopAssistant() {
        speech?.destroy(); speech = null
        tts?.stop(); tts?.shutdown(); tts = null
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 71) {
            if (needed.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) { watchCalls(); begin() }
            else { status.text = "İlk kurulumda gerekli izinler verilmelidir."; Toast.makeText(this, "Mikrofon, rehber ve arama izinlerini kabul edin.", Toast.LENGTH_LONG).show() }
        }
    }

    override fun onDestroy() { stopAssistant(); super.onDestroy() }
}
