package com.hanifeteyze.telefon

import android.Manifest
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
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
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import java.text.Normalizer
import java.util.Locale
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private var offlineRecognizer: OfflineRecognizer? = null
    @Volatile private var recording = false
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

    private fun downloadModelFile(url: String, target: File, label: String) {
        val temp = File(target.parentFile, target.name + ".part")
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 30000
                readTimeout = 60000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "HanifeTeyzeTelefon/2.2")
            }
            connection.connect()
            if (connection.responseCode !in 200..299) {
                throw IllegalStateException("$label indirilemedi (HTTP ${connection.responseCode})")
            }
            val total = connection.contentLengthLong
            connection.inputStream.use { input ->
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(1024 * 256)
                    var downloaded = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        downloaded += count
                        if (total > 0) {
                            val percent = (downloaded * 100 / total).toInt().coerceIn(0, 100)
                            runOnUiThread { setStatus("$label indiriliyor: %$percent") }
                        }
                    }
                    output.fd.sync()
                }
            }
            if (!temp.exists() || temp.length() < 100_000L) {
                throw IllegalStateException("$label dosyası eksik veya bozuk indi")
            }
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) throw IllegalStateException("$label dosyası kaydedilemedi")
        } finally {
            try { connection?.disconnect() } catch (_: Exception) {}
            if (temp.exists()) temp.delete()
        }
    }

    private fun loadOfflineModel() {
        if (modelReady || modelLoading) return
        modelLoading = true
        setStatus("Türkçe ses modeli kontrol ediliyor…")
        Thread {
            try {
                val modelDir = File(filesDir, "sherpa-whisper-base")
                if (!modelDir.exists()) modelDir.mkdirs()
                val encoder = File(modelDir, "base-encoder.int8.onnx")
                val decoder = File(modelDir, "base-decoder.int8.onnx")
                val tokens = File(modelDir, "base-tokens.txt")
                val complete = encoder.length() > 10_000_000L &&
                    decoder.length() > 10_000_000L && tokens.length() > 100_000L

                if (!complete) {
                    runOnUiThread {
                        setStatus("İlk kurulum: Türkçe ses modeli indirilecek. Wi-Fi önerilir.")
                        Toast.makeText(this, "İlk kurulum için internet gerekiyor. Model bir kez indirilecek, sonra internetsiz çalışacak.", Toast.LENGTH_LONG).show()
                    }
                    val baseUrl = "https://huggingface.co/csukuangfj/sherpa-onnx-whisper-base/resolve/main/"
                    downloadModelFile(baseUrl + "base-encoder.int8.onnx", encoder, "Türkçe model 1/3")
                    downloadModelFile(baseUrl + "base-decoder.int8.onnx", decoder, "Türkçe model 2/3")
                    downloadModelFile(baseUrl + "base-tokens.txt", tokens, "Türkçe model 3/3")
                }

                val config = OfflineRecognizerConfig(
                    featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
                    modelConfig = OfflineModelConfig(
                        whisper = OfflineWhisperModelConfig(
                            encoder = encoder.absolutePath,
                            decoder = decoder.absolutePath,
                            language = "tr",
                            task = "transcribe"
                        ),
                        tokens = tokens.absolutePath,
                        numThreads = 2,
                        provider = "cpu"
                    )
                )
                val recognizer = OfflineRecognizer(assetManager = null, config = config)
                runOnUiThread {
                    offlineRecognizer = recognizer
                    modelLoading = false
                    modelReady = true
                    setStatus("Hazır. Türkçe ses modeli telefona kaydedildi; artık internetsiz çalışır.")
                }
            } catch (e: Exception) {
                runOnUiThread {
                    modelLoading = false
                    setStatus("Model indirilemedi/açılamadı: ${e.message}. İnterneti kontrol edip tekrar deneyin.")
                    Toast.makeText(this, "Ses modeli kurulamadı. İnterneti kontrol edip tekrar deneyin.", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun startSearch() {
        if (needed.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) {
            Toast.makeText(this, "Lütfen istenen izinleri kabul edin.", Toast.LENGTH_LONG).show()
            return
        }
        if (!modelReady || offlineRecognizer == null) {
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
        if (!assistantRunning || isFinishing || callActive || recording) return
        val recognizer = offlineRecognizer ?: run { setStatus("Ses modeli henüz hazır değil."); return }
        recording = true
        setStatus("Dinliyorum… İnternet bağlantısı kullanılmıyor.")
        Thread {
            var audioRecord: AudioRecord? = null
            try {
                val sampleRate = 16000
                val minBuffer = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(4096)
                audioRecord = AudioRecord(MediaRecorder.AudioSource.MIC, sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuffer)
                if (audioRecord.state != AudioRecord.STATE_INITIALIZED) throw IllegalStateException("Mikrofon başlatılamadı")
                val chunk = ShortArray(2048)
                val samples = ArrayList<Float>(sampleRate * 7)
                var heardVoice = false
                var silentSamples = 0
                audioRecord.startRecording()
                while (recording && samples.size < sampleRate * 8) {
                    val n = audioRecord.read(chunk, 0, chunk.size)
                    if (n <= 0) continue
                    var energy = 0.0
                    for (i in 0 until n) {
                        val v = chunk[i].toFloat() / 32768.0f
                        samples.add(v)
                        energy += v * v
                    }
                    if (kotlin.math.sqrt(energy / n) > 0.012) { heardVoice = true; silentSamples = 0 }
                    else if (heardVoice) silentSamples += n
                    if (heardVoice && silentSamples >= sampleRate) break
                }
                audioRecord.stop()
                if (!recording) return@Thread
                if (samples.size < sampleRate / 3 || !heardVoice) {
                    runOnUiThread { if (assistantRunning) askAgain() }
                    return@Thread
                }
                val stream = recognizer.createStream()
                try {
                    stream.acceptWaveform(samples.toFloatArray(), sampleRate)
                    recognizer.decode(stream)
                    val text = recognizer.getResult(stream).text.trim()
                    runOnUiThread {
                        if (assistantRunning && waitingForName && text.isNotBlank()) processRecognizedText(text)
                        else if (assistantRunning && waitingForName) askAgain()
                    }
                } finally { stream.release() }
            } catch (e: Exception) {
                runOnUiThread { if (assistantRunning && waitingForName) { setStatus("Ses tanıma hatası: ${e.message}"); askAgain() } }
            } finally {
                try { audioRecord?.release() } catch (_: Exception) {}
                recording = false
            }
        }.start()
    }

    private fun processRecognizedText(text: String, alternatives: List<String> = emptyList()) {
        if (!waitingForName) return
        waitingForName = false
        recording = false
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
            recording = false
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
        recording = false
        tts?.stop()
        tts?.shutdown()
        tts = null
        try { offlineRecognizer?.release() } catch (_: Exception) {}
        offlineRecognizer = null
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
