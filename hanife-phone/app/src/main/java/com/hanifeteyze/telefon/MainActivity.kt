package com.hanifeteyze.telefon

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.provider.ContactsContract
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import android.speech.tts.TextToSpeech
import java.text.Normalizer
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private var speech: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var callActive = false
    private var previousCallState = TelephonyManager.CALL_STATE_IDLE
    private var offlineRecognition = false
    private var fallbackActive = false
    private val needed = arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF173B68.toInt()
        window.navigationBarColor = 0xFF173B68.toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(12, 12, 12, 12)
            setBackgroundColor(0xFFF4F7FB.toInt())
        }
        val green = Button(this).apply {
            text = "ARAMA EKRANI"
            textSize = 30f
            isAllCaps = false
            setTextColor(0xFFFFFFFF.toInt())
            background = circleBackground(0xFF159447.toInt())
            setOnClickListener { startSearch() }
        }
        val red = Button(this).apply {
            text = "UYGULAMAYI KAPAT"
            textSize = 27f
            isAllCaps = false
            setTextColor(0xFFFFFFFF.toInt())
            background = circleBackground(0xFFC62828.toInt())
            setOnClickListener { stopAssistant(); finish() }
        }
        root.addView(green, LinearLayout.LayoutParams(-1, 0, 1f).apply { bottomMargin = 8 })
        root.addView(red, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = 8 })
        setContentView(root)

        // Uygulama açıldığında yalnızca hazır bekler; sesli asistan kendiliğinden konuşmaz.
        tts = TextToSpeech(this, this)

        // Gerekli izinleri uygulama ilk açıldığında tek seferde iste.
        requestInitialPermissions()
    }

    private fun circleBackground(color: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
        setStroke(3, 0xFFFFFFFF.toInt())
    }

    override fun onInit(result: Int) {
        if (result == TextToSpeech.SUCCESS) {
            val turkish = Locale("tr", "TR")
            tts?.setLanguage(turkish)
            // Prefer a voice installed on the phone; never select a network-only TTS voice.
            val localVoice = tts?.voices?.firstOrNull {
                it.locale.language == "tr" && !it.isNetworkConnectionRequired
            }
            if (localVoice != null) tts?.voice = localVoice
        }
    }

    private fun requestInitialPermissions() {
        if (needed.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) {
            requestPermissions(needed, 71)
        }
    }

    private fun startSearch() {
        if (needed.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) {
            Toast.makeText(this, "Uygulamanın çalışması için ilk açılışta istenen izinleri kabul edin.", Toast.LENGTH_LONG).show()
            return
        }
        watchCalls()
        beginListeningFlow()
    }

    private fun say(message: String, then: (() -> Unit)? = null) {
        tts?.language = Locale("tr", "TR")
        val id = "hanife_" + System.nanoTime()
        tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, id)
        if (then != null) {
            val estimatedSpeechTime = 1500L + message.length * 65L
            window.decorView.postDelayed({ if (!isFinishing) then() }, estimatedSpeechTime)
        }
    }

    private fun beginListeningFlow() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            launchFallbackRecognition()
            return
        }
        // Android 12+ cihazlarda doğrudan cihaz içi tanımayı seç.
        // Daha eski cihazlarda çevrimdışı tanımayı tercih et; dil paketi yüklü olmalı.
        offlineRecognition = Build.VERSION.SDK_INT >= 31 &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(this)
        if (speech == null) {
            speech = if (offlineRecognition && Build.VERSION.SDK_INT >= 31) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            } else {
                SpeechRecognizer.createSpeechRecognizer(this)
            }.apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {
                    if (callActive || isFinishing) return
                    if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                        window.decorView.postDelayed({ listen() }, 700)
                    } else if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        Toast.makeText(this@MainActivity, "Mikrofon izni gerekli.", Toast.LENGTH_LONG).show()
                    } else {
                        // Xiaomi/MIUI cihazlarda servis oturumu başarısız olursa Android/Google konuşma ekranına geç.
                        launchFallbackRecognition()
                    }
                }
                override fun onResults(results: Bundle?) {
                    handleName(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty())
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
        }
        askForName()
    }

    private fun launchFallbackRecognition() {
        if (fallbackActive || callActive || isFinishing) return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "tr-TR")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Aramak istediğiniz kişinin adını söyleyin")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        try {
            fallbackActive = true
            startActivityForResult(intent, 72)
        } catch (_: Exception) {
            fallbackActive = false
            say("Bu telefonda sesli arama hizmeti açılamadı. Google uygulamasının sesli arama özelliğini kontrol etmek gerekiyor.")
        }
    }

    @Deprecated("Deprecated in Android API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 72) {
            fallbackActive = false
            if (resultCode == RESULT_OK) {
                val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
                handleName(spoken)
            } else {
                askAgain()
            }
        }
    }

    private fun askForName() {
        if (callActive || isFinishing) return
        say("Hanife Teyzem, kimi aramak istersin?") {
            window.decorView.postDelayed({ listen() }, 3000L)
        }
    }

    private fun listen() {
        if (isFinishing || callActive || needed.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "tr-TR")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            // Eski Android sürümlerinde sağlayıcıdan çevrimdışı tanımayı tercih etmesini ister.
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
        }
        try { speech?.startListening(intent) } catch (_: Exception) { askAgain() }
    }

    private fun askAgain() {
        if (!callActive && !isFinishing) {
            say("Hanife Teyzem, seni anlayamadım. Tekrar eder misin lütfen.") {
                window.decorView.postDelayed({ listen() }, 3000L)
            }
        }
    }

    private fun handleName(raw: String) {
        // "Ahmet oğlumu ara", "Hasan oğlumu arar mısın?" gibi doğal ifadelerden
        // akrabalık ve komut kelimelerini çıkar; rehberdeki kişi adını eşleştir.
        val ignoredWords = setOf(
            "ara", "arar", "misin", "musun", "telefon", "et", "beni", "aramak",
            "istiyorum", "lutfen", "oglum", "oglum", "oglumu", "kizim", "kizimi",
            "kizimi", "annem", "annemi", "babam", "babami", "esim", "esimi",
            "teyzem", "teyzemi", "amcam", "amcami", "kardesim", "kardesimi",
            "abim", "abimi", "ablami", "ablam", "dayim", "dayimi", "halam", "halami"
        )
        val words = normalize(raw).split(" ").filter { it.isNotBlank() && it !in ignoredWords }
        val spoken = words.joinToString(" ")
        if (spoken.isBlank()) { askAgain(); return }

        val candidates = readContacts().filter { contactEntry ->
            val contactWords = normalize(contactEntry.first).split(" ").filter { it.isNotBlank() }
            val nameInSpeech = contactWords.isNotEmpty() &&
                spoken.split(" ").windowed(contactWords.size, 1, partialWindows = false)
                    .any { it == contactWords }
            val speechIsPartOfName = words.isNotEmpty() &&
                contactWords.windowed(words.size, 1, partialWindows = false).any { it == words }
            nameInSpeech || speechIsPartOfName
        }
        val selected = candidates.distinctBy { normalize(it.first) to it.second }.singleOrNull()
        if (selected == null) { askAgain(); return }

        callActive = true
        speech?.stopListening()
        say("Hanife Teyzem, ${selected.first} aranıyor.") {
            try {
                if (checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                    startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(selected.second))))
                } else {
                    callActive = false
                    askAgain()
                }
            } catch (_: Exception) {
                callActive = false
                askAgain()
            }
        }
    }

    private fun readContacts(): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return result
        contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            null, null, null
        )?.use { c ->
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
        val tr = value.lowercase(Locale("tr", "TR"))
            .replace("ı", "i").replace("ş", "s").replace("ğ", "g")
            .replace("ü", "u").replace("ö", "o").replace("ç", "c")
        return Normalizer.normalize(tr, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ").trim()
    }

    @Suppress("DEPRECATION")
    private fun watchCalls() {
        val manager = getSystemService(TELEPHONY_SERVICE) as TelephonyManager
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
            manager.listen(object : PhoneStateListener() {
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    if (callActive && previousCallState != TelephonyManager.CALL_STATE_IDLE && state == TelephonyManager.CALL_STATE_IDLE) {
                        callActive = false
                        // Görüşme bittikten sonra bilgi verir; otomatik dinlemeyi yeniden başlatmaz.
                        say("Hanife Teyzem, görüşmeniz bitti. Uygulamayı kırmızı düğmeden kapatabilirsiniz.")
                    }
                    if (state == TelephonyManager.CALL_STATE_OFFHOOK) callActive = true
                    previousCallState = state
                }
            }, PhoneStateListener.LISTEN_CALL_STATE)
        }
    }

    private fun stopAssistant() {
        speech?.destroy()
        speech = null
        tts?.stop()
        tts?.shutdown()
        tts = null
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 71) {
            if (needed.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) {
                watchCalls()
                Toast.makeText(this, "Kurulum tamamlandı. Yeşil düğmeye basarak arama yapabilirsiniz.", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, "İzinler eksik. Uygulamanın çalışması için izinleri kabul edin.", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onDestroy() {
        stopAssistant()
        super.onDestroy()
    }
}
