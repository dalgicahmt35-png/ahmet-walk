package com.hanifeteyze.telefon

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import org.json.JSONObject
import org.json.JSONArray
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService
import java.text.Normalizer
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener, RecognitionListener {
    private var model: Model? = null
    private var speechService: SpeechService? = null
    private var tts: TextToSpeech? = null
    private var transcriptView: TextView? = null
    private var statusView: TextView? = null
    private var callActive = false
    private var previousCallState = TelephonyManager.CALL_STATE_IDLE
    private var waitingForName = false
    private var awaitingConfirmation = false
    private var awaitingCallApproval = false
    private var pendingContact: Pair<String, String>? = null
    private var modelReady = false
    private var modelLoading = false
    private var assistantRunning = false
    private val needed = arrayOf(
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.READ_CONTACTS,
        Manifest.permission.CALL_PHONE,
        Manifest.permission.READ_PHONE_STATE
    )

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
        val transcript = TextView(this).apply {
            text = "Konuşmanız burada görünecek."
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(0xFF173B68.toInt())
            setPadding(12, 16, 12, 16)
            setBackground(roundBackground(0xFFFFFFFF.toInt()))
        }
        transcriptView = transcript
        root.addView(transcript, LinearLayout.LayoutParams(-1, 0, 0.7f).apply { bottomMargin = 8 })

        val status = TextView(this).apply {
            text = "Hazır"
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(0xFF40536A.toInt())
            setPadding(8, 4, 8, 8)
        }
        statusView = status
        root.addView(status, LinearLayout.LayoutParams(-1, 0, 0.25f))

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

        tts = TextToSpeech(this, this)
        requestInitialPermissions()
    }

    private fun roundBackground(color: Int) = GradientDrawable().apply {
        cornerRadius = 24f
        setColor(color)
        setStroke(2, 0xFFD7E1EC.toInt())
    }

    private fun circleBackground(color: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
        setStroke(3, 0xFFFFFFFF.toInt())
    }

    override fun onInit(result: Int) {
        if (result == TextToSpeech.SUCCESS) {
            val turkish = Locale("tr", "TR")
            tts?.language = turkish
            val localVoice = tts?.voices?.firstOrNull {
                it.locale.language == "tr" && !it.isNetworkConnectionRequired
            }
            if (localVoice != null) tts?.voice = localVoice
        }
    }

    private fun requestInitialPermissions() {
        if (needed.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) {
            requestPermissions(needed, 71)
        } else {
            // Model is loaded only when the user presses the call button.
            // This keeps startup lightweight and avoids closing on low-memory phones.
            watchCalls()
        }
    }

    private fun loadOfflineModel() {
        if (modelReady || modelLoading) return
        modelLoading = true
        setStatus("Çevrimdışı Türkçe ses modeli hazırlanıyor…")
        StorageService.unpack(
            this,
            "model-tr",
            "model-tr",
            { unpacked ->
                model = unpacked
                modelLoading = false
                modelReady = true
                setStatus("Hazır. Yeşil düğmeye basabilirsiniz.")
            },
            { error ->
                modelLoading = false
                setStatus("Çevrimdışı ses modeli açılamadı: ${error.message}")
                Toast.makeText(this, "Türkçe ses modeli yüklenemedi.", Toast.LENGTH_LONG).show()
            }
        )
    }

    private fun startSearch() {
        if (needed.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) {
            Toast.makeText(this, "Lütfen istenen izinleri kabul edin.", Toast.LENGTH_LONG).show()
            return
        }
        if (!modelReady || model == null) {
            loadOfflineModel()
            setStatus("Türkçe çevrimdışı ses modeli hazırlanıyor. Biraz bekleyin.")
            return
        }
        watchCalls()
        assistantRunning = true
        awaitingConfirmation = false
        awaitingCallApproval = false
        pendingContact = null
        waitingForName = true
        transcriptView?.text = "Sizi dinlemeye hazırlanıyorum…"
        say("Hanife Teyzem, kimi aramak istersin?") {
            startOfflineListening()
        }
    }

    private fun say(message: String, then: (() -> Unit)? = null) {
        val engine = tts
        if (engine == null) {
            then?.invoke()
            return
        }
        engine.language = Locale("tr", "TR")
        val id = "hanife_" + System.nanoTime()
        if (then != null) {
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) {
                    if (utteranceId == id) runOnUiThread { if (!isFinishing) then() }
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    if (utteranceId == id) runOnUiThread { if (!isFinishing) then() }
                }
            })
        }
        engine.speak(message, TextToSpeech.QUEUE_FLUSH, null, id)
        setStatus(message)
    }

    private fun buildSpeechGrammar(): String {
        val phrases = linkedSetOf<String>()
        if (awaitingConfirmation || awaitingCallApproval) {
            // Her iki onay aşamasında da yalnızca evet/hayır komutlarını dinle.
            phrases.addAll(listOf(
                "evet", "evet tamam", "evet olur", "tamam", "olur",
                "onay", "onay veriyorum", "onayliyorum", "onaylıyorum",
                "evet onay veriyorum", "evet onayliyorum", "evet onaylıyorum",
                "hayır", "hayir", "iptal", "istemiyorum", "vazgeç"
            ))
        } else {
            phrases.add("[unk]")
            phrases.addAll(listOf("kızım", "oğlum", "amca", "teyze", "annem", "babam"))
            readContacts().forEach { contact ->
                val name = contact.first.trim().lowercase(Locale("tr", "TR"))
                if (name.isNotBlank()) {
                    phrases.add(name)
                    val parts = name.split(Regex("\\s+")).filter { it.isNotBlank() }
                    phrases.addAll(parts)
                    parts.forEach { part ->
                        listOf("kızım", "oğlum", "amca", "teyze").forEach { suffix ->
                            phrases.add("$part $suffix")
                        }
                    }
                }
            }
        }
        return JSONArray(phrases.toList()).toString()
    }

    private fun extractAlternatives(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONObject(json).optJSONArray("alternatives") ?: return emptyList()
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.optString("text")?.trim()?.takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun startOfflineListening() {
        if (!assistantRunning || isFinishing || callActive) return
        try {
            speechService?.stop()
            speechService = null
            // Önce rehberdeki isimleri içeren kısıtlı sözlük denenir.
            // Model desteklemiyorsa mevcut genel tanımaya güvenli şekilde dönülür.
            val recognizer = try {
                Recognizer(model, 16000.0f, buildSpeechGrammar())
            } catch (_: Exception) {
                Recognizer(model, 16000.0f)
            }
            try { recognizer.setMaxAlternatives(5) } catch (_: Exception) { }
            speechService = SpeechService(recognizer, 16000.0f).also {
                it.startListening(this)
            }
            setStatus("Dinliyorum… İnternet bağlantısı kullanılmıyor.")
        } catch (error: Exception) {
            setStatus("Ses tanıma başlatılamadı: ${error.message}")
            say("Hanife Teyzem, şu anda sesini alamıyorum. Lütfen tekrar deneyelim.") {
                startOfflineListening()
            }
        }
    }

    override fun onPartialResult(hypothesis: String?) {
        val text = extractText(hypothesis)
        if (text.isNotBlank()) runOnUiThread {
            transcriptView?.text = "Duyduğum: $text"
            setStatus("Sizi dinliyorum…")
        }
    }

    override fun onResult(hypothesis: String?) {
        val text = extractText(hypothesis)
        if (text.isBlank() || !waitingForName) return
        val alternatives = extractAlternatives(hypothesis)
        runOnUiThread { processRecognizedText(text, alternatives) }
    }

    override fun onFinalResult(hypothesis: String?) {
        val text = extractText(hypothesis)
        if (text.isNotBlank()) runOnUiThread {
            if (waitingForName) processRecognizedText(text, extractAlternatives(hypothesis))
        }
    }

    override fun onError(exception: Exception?) {
        runOnUiThread {
            if (assistantRunning && waitingForName && !callActive) {
                setStatus("Ses tanıma hatası: ${exception?.message ?: "Bilinmeyen hata"}")
                askAgain()
            }
        }
    }

    override fun onTimeout() {
        runOnUiThread {
            if (assistantRunning && waitingForName && !callActive) askAgain()
        }
    }

    private fun extractText(json: String?): String {
        if (json.isNullOrBlank()) return ""
        return try {
            val result = JSONObject(json)
            result.optString("text").trim().ifBlank {
                result.optJSONArray("alternatives")
                    ?.optJSONObject(0)?.optString("text")?.trim().orEmpty()
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun processRecognizedText(text: String, alternatives: List<String> = emptyList()) {
        if (!waitingForName) return
        waitingForName = false
        speechService?.stop()
        speechService = null
        transcriptView?.text = "Söylediğiniz: $text"
        if (awaitingConfirmation || awaitingCallApproval) {
            // Hem kişi doğrulamasını hem arama iznini onay/hayır akışına gönder.
            handleConfirmation(text)
        } else {
            pendingContact = null
            handleName(text, alternatives)
        }
    }

    private fun askAgain() {
        if (!assistantRunning || callActive || isFinishing) return
        awaitingConfirmation = false
        awaitingCallApproval = false
        pendingContact = null
        waitingForName = true
        say("Hanife Teyzem, anlayamadım. Kimi aramak istersin?") {
            startOfflineListening()
        }
    }

    private fun handleName(raw: String, alternatives: List<String> = emptyList()) {
        val ignoredWords = setOf(
            "ara", "arar", "misin", "musun", "telefon", "et", "beni", "aramak",
            "istiyorum", "lutfen", "oglum", "oglumu", "kizim", "kizimi", "annem",
            "annemi", "babam", "babami", "esim", "esimi", "teyzem", "teyzemi",
            "amcam", "amcami", "kardesim", "kardesimi", "abim", "abimi", "ablami",
            "ablam", "dayim", "dayimi", "halam", "halami"
        )
        val variants = (listOf(raw) + alternatives).map { spoken ->
            normalize(spoken).split(" ").filter { it.isNotBlank() && it !in ignoredWords }
        }.filter { it.isNotEmpty() }
        if (variants.isEmpty()) { askAgain(); return }

        val contacts = readContacts()
        // Rehberdeki isimleri konuşma tanımanın küçük yazım hatalarına karşı puanla.
        // Aynı söylenen kelime iki ayrı isim kelimesini eşleştiremez.
        fun wordDistance(a: String, b: String): Int {
            if (a == b) return 0
            val limit = when {
                minOf(a.length, b.length) >= 7 -> 2
                minOf(a.length, b.length) >= 4 -> 1
                else -> return Int.MAX_VALUE
            }
            val distance = editDistance(a, b)
            return if (distance <= limit) distance else Int.MAX_VALUE
        }
        fun scoreContact(contactName: String): Int {
            val nameWords = normalize(contactName).split(" ").filter { it.isNotBlank() }
            if (nameWords.isEmpty()) return Int.MAX_VALUE
            var best = Int.MAX_VALUE
            for (spokenWords in variants) {
                val used = mutableSetOf<Int>()
                var total = 0
                var matched = 0
                for (nameWord in nameWords) {
                    val candidate = spokenWords.indices
                        .filter { it !in used }
                        .map { index -> Triple(wordDistance(nameWord, spokenWords[index]), index, spokenWords[index]) }
                        .filter { it.first != Int.MAX_VALUE }
                        .minByOrNull { it.first }
                    if (candidate != null) {
                        total += candidate.first
                        used.add(candidate.second)
                        matched++
                    }
                }
                if (matched == nameWords.size) total -= 2
                if (matched > 0) {
                    // Eksik isim kelimeleri ve fazladan duyulan kelimeler puanı düşürür.
                    val score = total + (nameWords.size - matched) * 4 + (spokenWords.size - used.size)
                    if (score < best) best = score
                }
            }
            return best
        }
        val ranked = contacts
            .groupBy { normalize(it.first) }
            .mapNotNull { (_, rows) ->
                val score = scoreContact(rows.first().first)
                if (score == Int.MAX_VALUE) null else Triple(score, rows.first(), rows.first().first)
            }
            .sortedBy { it.first }

        val bestScore = ranked.firstOrNull()?.first
        val bestMatches = if (bestScore == null) emptyList() else ranked.filter { it.first == bestScore }
        val selected = bestMatches.singleOrNull()?.second
        if (selected == null) {
            pendingContact = null
            awaitingConfirmation = false
            awaitingCallApproval = false
            transcriptView?.text = "Söylediğiniz: $raw"
            say("Hanife Teyzem, söylediğiniz isme uygun kişiyi bulamadım. Lütfen ismi tekrar söyleyin.") {
                waitingForName = true
                startOfflineListening()
            }
            return
        }

        pendingContact = selected
        awaitingConfirmation = true
        awaitingCallApproval = false
        transcriptView?.text = "Duyduğum: $raw\\nBulduğum kişi: ${selected.first}"
        say("Hanife Teyzem, aramak istediğin kişi ${selected.first}, bu kişi mi?") {
            waitingForName = true
            startOfflineListening()
        }
    }

    private fun handleConfirmation(raw: String) {
        val answer = normalize(raw)
        val words = answer.split(" ").filter { it.isNotBlank() }
        val no = words.any { it in setOf("hayir", "yok", "istemiyorum", "vazgec", "iptal", "arama") }
        val yes = words.any { it in setOf("evet", "onayliyorum", "tamam", "olur", "ara", "onay") }

        if (no) {
            pendingContact = null
            awaitingConfirmation = false
            awaitingCallApproval = false
            waitingForName = false
            assistantRunning = false
            speechService?.stop()
            speechService = null
            transcriptView?.text = "İşlem iptal edildi."
            say("Peki Hanife Teyzem, işlem iptal edildi.")
            return
        }
        if (yes) {
            val contact = pendingContact
            if (contact == null) {
                askAgain()
                return
            }
            if (awaitingConfirmation && !awaitingCallApproval) {
                // İlk evet yalnızca bulunan kişi kimliğini onaylar.
                awaitingConfirmation = false
                awaitingCallApproval = true
                transcriptView?.text = "Kişi doğrulandı: ${contact.first}"
                say("Tamam Hanife Teyzem. ${contact.first} kişisini aramamı onaylıyor musun?") {
                    waitingForName = true
                    startOfflineListening()
                }
                return
            }
            if (awaitingCallApproval) {
                awaitingCallApproval = false
                callContact(contact)
                return
            }
            askAgain()
            return
        }

        transcriptView?.text = "Söylediğiniz: $raw\\n\\nLütfen evet veya hayır deyin."
        say("Lütfen evet ya da hayır deyin.") {
            waitingForName = true
            startOfflineListening()
        }
    }

    private fun callContact(contact: Pair<String, String>) {
        pendingContact = null
        awaitingConfirmation = false
        awaitingCallApproval = false
        callActive = true
        assistantRunning = false
        transcriptView?.text = "Şu anda ${contact.first} aranıyor."
        say("Şu anda ${contact.first} aranıyor.") {
            try {
                if (checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                    startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(contact.second))))
                } else {
                    callActive = false
                    setStatus("Arama izni verilmedi.")
                }
            } catch (_: Exception) {
                callActive = false
                setStatus("Arama başlatılamadı.")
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
        )?.use { cursor ->
            val nameCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val phoneCol = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (cursor.moveToNext()) {
                val name = cursor.getString(nameCol).orEmpty()
                val phone = cursor.getString(phoneCol).orEmpty()
                if (name.isNotBlank() && phone.isNotBlank()) result.add(name to phone)
            }
        }
        return result
    }

    private fun editDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var previous = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val current = IntArray(b.length + 1)
            current[0] = i + 1
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                current[j + 1] = minOf(current[j] + 1, previous[j + 1] + 1, previous[j] + cost)
            }
            previous = current
        }
        return previous[b.length]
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

    private fun setStatus(message: String) {
        statusView?.text = message
    }

    @Suppress("DEPRECATION")
    private fun watchCalls() {
        val manager = getSystemService(TELEPHONY_SERVICE) as TelephonyManager
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
            manager.listen(object : PhoneStateListener() {
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    if (callActive && previousCallState != TelephonyManager.CALL_STATE_IDLE &&
                        state == TelephonyManager.CALL_STATE_IDLE) {
                        callActive = false
                        setStatus("Görüşme sona erdi.")
                        say("Hanife Teyzem, görüşmeniz bitti. Uygulamayı kırmızı düğmeden kapatabilirsiniz.")
                    }
                    if (state == TelephonyManager.CALL_STATE_OFFHOOK) callActive = true
                    previousCallState = state
                }
            }, PhoneStateListener.LISTEN_CALL_STATE)
        }
    }

    private fun stopAssistant() {
        assistantRunning = false
        waitingForName = false
        awaitingConfirmation = false
        awaitingCallApproval = false
        pendingContact = null
        speechService?.stop()
        speechService = null
        tts?.stop()
        tts?.shutdown()
        tts = null
        model?.close()
        model = null
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 71) {
            if (needed.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) {
                // Defer the large offline model load until the user taps ARAMA EKRANI.
                watchCalls()
                Toast.makeText(this, "Kurulum tamamlandı. Yeşil düğmeye basabilirsiniz.", Toast.LENGTH_LONG).show()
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

// Contact recognition rebuild trigger
