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
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.SpeechService
import org.vosk.android.RecognitionListener as VoskRecognitionListener
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream
import java.util.concurrent.Executors
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.text.Normalizer
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private var speechService: SpeechService? = null
    private var voskModel: Model? = null
    private var listening = false
    private var handledUtterance = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val downloadExecutor = Executors.newSingleThreadExecutor()
    private val modelUrl = "https://huggingface.co/localstack/vosk-models/resolve/main/vosk-model-small-tr-0.3.zip"
    private val modelFolder = "models/vosk-model-small-tr-0.3"
    private var tts: TextToSpeech? = null
    private var transcriptView: TextView? = null
    private var statusView: TextView? = null
    private var callActive = false
    private var previousCallState = TelephonyManager.CALL_STATE_IDLE
    private var waitingForName = false
    private var awaitingConfirmation = false
    private var awaitingCallApproval = false
    private var pendingContact: Pair<String, String>? = null
    private var assistantRunning = false
    private var modelDownloadInProgress = false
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
        // Download the Turkish offline model automatically on the first launch.
        ensureModelAndStart()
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
            // Microphone and contact permissions are requested separately from model setup.
            watchCalls()
        }
    }

    private fun startSearch() {
        if (needed.any { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) {
            Toast.makeText(this, "Lütfen istenen izinleri kabul edin.", Toast.LENGTH_LONG).show()
            return
        }
        watchCalls()
        assistantRunning = true
        transcriptView?.text = "Türkçe ses modeli kontrol ediliyor…"
        ensureModelAndStart()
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

    private fun startListening() {
        if (!assistantRunning || isFinishing || callActive || listening) return
        val model = voskModel ?: run { setStatus("Türkçe ses modeli hazır değil."); return }
        try {
            val recognizer = Recognizer(model, 16000.0f)
            val service = SpeechService(recognizer, 16000.0f)
            speechService = service
            handledUtterance = false
            listening = true
            setStatus("Dinliyorum… İnternet gerekmiyor.")
            service.startListening(object : VoskRecognitionListener {
                override fun onPartialResult(hypothesis: String?) {
                    val text = parseVoskText(hypothesis)
                    if (text.isNotBlank()) setStatus("Duyuyorum: $text")
                }
                override fun onResult(hypothesis: String?) { deliverVoskResult(hypothesis) }
                override fun onFinalResult(hypothesis: String?) { deliverVoskResult(hypothesis) }
                override fun onError(exception: Exception?) {
                    listening = false
                    releaseSpeechService()
                    if (assistantRunning && waitingForName && !isFinishing) askAgain()
                }
                override fun onTimeout() {
                    listening = false
                    releaseSpeechService()
                    if (assistantRunning && waitingForName && !isFinishing) askAgain()
                }
            }, 12000)
        } catch (_: Exception) {
            listening = false
            setStatus("Mikrofon başlatılamadı. Tekrar deneyin.")
            say("Mikrofonu başlatamadım. Lütfen tekrar deneyelim.")
        }
    }

    private fun parseVoskText(json: String?): String {
        if (json.isNullOrBlank()) return ""
        return try { JSONObject(json).optString("text", "").trim() } catch (_: Exception) { "" }
    }

    private fun deliverVoskResult(json: String?) {
        if (handledUtterance || !assistantRunning || !waitingForName) return
        val spoken = parseVoskText(json)
        if (spoken.isBlank()) return
        handledUtterance = true
        listening = false
        releaseSpeechService()
        processRecognizedText(spoken)
    }

    private fun releaseSpeechService() {
        val service = speechService
        speechService = null
        try { service?.cancel(); service?.shutdown() } catch (_: Exception) {}
    }

    private fun findTurkishModelDirectory(): File? {
        val expected = File(filesDir, modelFolder)
        if (File(expected, "final.mdl").isFile) return expected
        return filesDir.walkTopDown().firstOrNull { file ->
            file.isFile && file.name == "final.mdl" &&
                file.parentFile?.absolutePath?.contains("vosk-model-small-tr-0.3") == true
        }?.parentFile
    }

    private fun ensureModelAndStart() {
        if (voskModel != null) { beginNamePrompt(); return }
        if (modelDownloadInProgress) return
        val directory = findTurkishModelDirectory()
        if (directory != null) {
            setStatus("Türkçe ses modeli yükleniyor…")
            downloadExecutor.execute {
                try {
                    val loaded = Model(directory.absolutePath)
                    mainHandler.post {
                        voskModel = loaded
                        if (assistantRunning && !isFinishing) beginNamePrompt()
                    }
                } catch (_: Exception) {
                    mainHandler.post { setStatus("Model açılamadı. Yeşil düğmeye tekrar basın.") }
                }
            }
            return
        }
        modelDownloadInProgress = true
        setStatus("Türkçe ses modeli indiriliyor. Yaklaşık 37 MB…")
        downloadExecutor.execute {
            val zipFile = File(cacheDir, "vosk-tr-model.zip")
            var failureStage = "indirme"
            try {
                val connection = (URL(modelUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20000
                    readTimeout = 30000
                    instanceFollowRedirects = true
                }
                connection.connect()
                if (connection.responseCode !in 200..299) throw java.io.IOException("Model sunucusuna ulaşılamadı")
                val total = connection.contentLengthLong
                BufferedInputStream(connection.inputStream).use { input ->
                    FileOutputStream(zipFile).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var count: Int
                        var downloaded = 0L
                        while (input.read(buffer).also { count = it } != -1) {
                            output.write(buffer, 0, count)
                            downloaded += count
                            if (downloaded % (1024 * 1024) < buffer.size) {
                                val percent = if (total > 0) (downloaded * 100 / total).toInt() else -1
                                mainHandler.post { if (!isFinishing) setStatus(if (percent >= 0) "Türkçe model indiriliyor: %$percent" else "Türkçe model indiriliyor…") }
                            }
                        }
                    }
                }
                connection.disconnect()
                if (total > 0 && zipFile.length() != total) throw java.io.IOException("Eksik indirme: ${zipFile.length()} / $total bayt")
                failureStage = "dosya doğrulama"
                val digest = java.security.MessageDigest.getInstance("SHA-256")
                zipFile.inputStream().use { stream ->
                    val checkBuffer = ByteArray(64 * 1024)
                    var read: Int
                    while (stream.read(checkBuffer).also { read = it } != -1) digest.update(checkBuffer, 0, read)
                }
                val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
                if (actualHash != "8c8d07cec1bce31add14967c16891c84152cdf76d391e33c08278119b9ea96e5") throw java.io.IOException("SHA-256 uyuşmadı: $actualHash")
                mainHandler.post { if (!isFinishing) setStatus("İndirme %100. Model arşivi açılıyor…") }
                failureStage = "ZIP açma"
                ZipInputStream(BufferedInputStream(zipFile.inputStream())).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        val out = File(filesDir, entry.name).canonicalFile
                        if (!out.path.startsWith(filesDir.canonicalPath + File.separator)) throw java.io.IOException("Geçersiz model arşivi")
                        if (entry.isDirectory) out.mkdirs() else {
                            out.parentFile?.mkdirs()
                            FileOutputStream(out).use { output ->
                                val buffer = ByteArray(64 * 1024)
                                var n: Int
                                while (zip.read(buffer).also { n = it } != -1) output.write(buffer, 0, n)
                            }
                        }
                        zip.closeEntry()
                        entry = zip.nextEntry
                    }
                }
                zipFile.delete()
                failureStage = "model dosyalarını kontrol etme"
                val extractedModelDirectory = findTurkishModelDirectory()
                    ?: throw java.io.IOException("ZIP içinde vosk-model-small-tr-0.3/final.mdl bulunamadı. Arşiv klasör yapısı beklenenden farklı.")
                failureStage = "Vosk modelini açma"
                val loaded = Model(extractedModelDirectory.absolutePath)
                mainHandler.post {
                    voskModel = loaded
                    modelDownloadInProgress = false
                    if (!isFinishing && assistantRunning) {
                        setStatus("Türkçe ses modeli hazır. Bundan sonra çevrimdışı çalışabilir.")
                        beginNamePrompt()
                    }
                }
            } catch (e: Exception) {
                zipFile.delete()
                mainHandler.post {
                    modelDownloadInProgress = false
                    if (!isFinishing) {
                        val detail = e.message ?: e.javaClass.simpleName
                        setStatus("Hata ($failureStage): $detail")
                        Toast.makeText(this, "Model hatası ($failureStage): $detail", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun beginNamePrompt() {
        if (!assistantRunning || isFinishing) return
        awaitingConfirmation = false
        awaitingCallApproval = false
        pendingContact = null
        waitingForName = true
        transcriptView?.text = "Konuşmanız burada görünecek."
        say("Hanife Teyzem, kimi aramak istersin?") { startListening() }
    }

    private fun processRecognizedText(text: String, alternatives: List<String> = emptyList()) {
        if (!waitingForName) return
        waitingForName = false
        listening = false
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
            startListening()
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
                startListening()
            }
            return
        }

        pendingContact = selected
        awaitingConfirmation = true
        awaitingCallApproval = false
        transcriptView?.text = "Duyduğum: $raw\\nBulduğum kişi: ${selected.first}"
        say("Hanife Teyzem, aramak istediğin kişi ${selected.first}, bu kişi mi?") {
            waitingForName = true
            startListening()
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
            listening = false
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
                    startListening()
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
            startListening()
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
        listening = false
        tts?.stop()
        tts?.shutdown()
        tts = null
        releaseSpeechService()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 71) {
            if (needed.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }) {
                watchCalls()
                Toast.makeText(this, "Kurulum tamamlandı. İlk kullanımda internetten Türkçe ses modeli indirilecek.", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, "İzinler eksik. Uygulamanın çalışması için izinleri kabul edin.", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onDestroy() {
        stopAssistant()
        try { voskModel?.close() } catch (_: Exception) {}
        voskModel = null
        downloadExecutor.shutdownNow()
        super.onDestroy()
    }
}

// Contact recognition rebuild trigger
