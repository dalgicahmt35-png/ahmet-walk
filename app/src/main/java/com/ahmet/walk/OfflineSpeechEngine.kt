package com.ahmet.walk

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.SpeechService
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

object OfflineSpeechEngine {
    private const val MODEL_DIR = "vosk-model-small-tr-0.3"
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var model: Model? = null
    @Volatile private var service: SpeechService? = null

    fun modelDirectory(context: Context) = File(context.filesDir, MODEL_DIR)
    fun isInstalled(context: Context): Boolean =
        File(modelDirectory(context), "conf/model.conf").exists() ||
        File(modelDirectory(context), "am/final.mdl").exists()

    fun initialize(context: Context, onReady: () -> Unit, onError: (String) -> Unit) {
        if (model != null) { onReady(); return }
        Thread {
            try {
                val dir = modelDirectory(context)
                if (!isInstalled(context)) throw IllegalStateException("Türkçe çevrimdışı ses modeli henüz indirilmedi.")
                val loaded = Model(dir.absolutePath)
                model = loaded
                main.post { onReady() }
            } catch (e: Exception) {
                main.post { onError(e.message ?: "Ses modeli açılamadı.") }
            }
        }.start()
    }

    @Synchronized
    fun listen(context: Context, onText: (String) -> Unit, onError: (String) -> Unit) {
        val loaded = model
        if (loaded == null) {
            onError("Çevrimdışı Türkçe ses modeli hazır değil. Çevrimdışı hazırlık ekranını aç.")
            return
        }
        stop()
        try {
            val recognizer = Recognizer(loaded, 16000.0f)
            val current = SpeechService(recognizer, 16000.0f)
            service = current
            val delivered = AtomicBoolean(false)
            current.startListening(object : org.vosk.android.RecognitionListener {
                private fun deliver(json: String) {
                    if (!delivered.compareAndSet(false, true)) return
                    val value = try { JSONObject(json).optString("text", "") } catch (_: Exception) { "" }
                    if (value.isNotBlank()) main.post { onText(value) }
                    else main.post { onError("Söylenen söz anlaşılamadı. Tekrar deneyin.") }
                }
                // Ara sonuçlar çoğu zaman yarım kelimedir; yalnızca konuşma tamamlanınca işle.
                override fun onResult(hypothesis: String?) {}
                override fun onFinalResult(hypothesis: String?) { if (!hypothesis.isNullOrBlank()) deliver(hypothesis) }
                override fun onPartialResult(hypothesis: String?) {}
                override fun onError(exception: Exception?) {
                    if (delivered.compareAndSet(false, true)) main.post { onError(exception?.message ?: "Mikrofon dinlemesi başarısız.") }
                }
                override fun onTimeout() {
                    if (delivered.compareAndSet(false, true)) main.post { onError("Ses algılanmadı. Tekrar deneyin.") }
                }
            })
        } catch (e: Exception) {
            onError(e.message ?: "Çevrimdışı ses tanıma başlatılamadı.")
        }
    }

    @Synchronized
    fun stop() {
        try { service?.stop(); service?.shutdown() } catch (_: Exception) {}
        service = null
    }
}
