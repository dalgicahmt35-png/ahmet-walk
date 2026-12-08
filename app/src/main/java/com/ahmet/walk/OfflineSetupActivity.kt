package com.ahmet.walk

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.graphics.Color
import org.maplibre.android.MapLibre
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition
import org.maplibre.android.geometry.LatLngBounds
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

class OfflineSetupActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private val handler = Handler(Looper.getMainLooper())
    private val styleUrl = "https://tiles.openfreemap.org/styles/liberty"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MapLibre.getInstance(applicationContext)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(28, 30, 28, 28)
            setBackgroundColor(Color.rgb(241, 246, 243))
        }
        root.addView(TextView(this).apply {
            text = "ÇEVRİMDIŞI HAZIRLIK"
            textSize = 22f
            setTextColor(Color.rgb(22,105,65))
            setTypeface(null, 1)
        })
        root.addView(TextView(this).apply {
            text = "İnternet açıkken aşağıdaki dosyaları bir kez indir. İndirme bitince ses tanıma ve indirilen harita internet olmadan kullanılabilir."
            textSize = 14f
            setTextColor(Color.DKGRAY)
            setPadding(0, 12, 0, 18)
        })
        status = TextView(this).apply { text = "Hazırlık bekleniyor."; textSize = 14f; setTextColor(Color.DKGRAY) }
        root.addView(status)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; progress = 0 }
        root.addView(progress, LinearLayout.LayoutParams(-1, 12).apply { topMargin = 10; bottomMargin = 12 })
        root.addView(Button(this).apply {
            text = "1. Türkçe çevrimdışı ses modelini indir"
            isAllCaps = false
            setOnClickListener { downloadVoiceModel() }
        }, LinearLayout.LayoutParams(-1, 54))
        root.addView(Button(this).apply {
            text = "2. İstanbul haritasını indir (iki yaka)"
            isAllCaps = false
            setOnClickListener { downloadIstanbulMap() }
        }, LinearLayout.LayoutParams(-1, 54).apply { topMargin = 10 })
        root.addView(Button(this).apply {
            text = "Telefonun çevrimdışı Türkçe ses ayarları"
            isAllCaps = false
            setOnClickListener {
                try { startActivity(android.content.Intent("com.android.settings.TTS_SETTINGS")) }
                catch (_: Exception) { status.text = "Ayarlar > Genel yönetim > Metinden konuşmaya bölümünden Türkçe ses verisini indir." }
            }
        }, LinearLayout.LayoutParams(-1, 54).apply { topMargin = 10 })
        root.addView(Button(this).apply {
            text = "Geri dön"
            isAllCaps = false
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(-1, 50).apply { topMargin = 18 })
        setContentView(root)
        refreshInstalledState()
    }

    private fun refreshInstalledState() {
        val voice = OfflineSpeechEngine.isInstalled(this)
        status.text = if (voice) "Türkçe çevrimdışı ses modeli telefonda hazır. Harita indirmesi ayrıca yapılmalı." else "Türkçe ses modeli henüz indirilmedi."
    }

    private fun downloadVoiceModel() {
        if (!OfflineSpeechEngine.isInstalled(this)) {
            status.text = "Türkçe ses modeli indiriliyor..."
            progress.progress = 0
            Thread {
                val zip = File(cacheDir, "vosk-tr.zip")
                val temp = File(filesDir, "vosk-model-extract")
                try {
                    val connection = URL("https://alphacephei.com/vosk/models/vosk-model-small-tr-0.3.zip").openConnection() as HttpURLConnection
                    connection.connectTimeout = 20000
                    connection.readTimeout = 60000
                    connection.connect()
                    val total = connection.contentLength
                    connection.inputStream.use { input ->
                        FileOutputStream(zip).use { output ->
                            val buffer = ByteArray(8192)
                            var count: Int
                            var done = 0
                            while (input.read(buffer).also { count = it } >= 0) {
                                output.write(buffer, 0, count)
                                done += count
                                if (total > 0) {
                                    val pct = (done * 100 / total).coerceIn(0,100)
                                    handler.post { progress.progress = pct; status.text = "Türkçe model indiriliyor: %$pct" }
                                }
                            }
                        }
                    }
                    if (temp.exists()) temp.deleteRecursively()
                    temp.mkdirs()
                    ZipInputStream(zip.inputStream().buffered()).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            val name = entry.name.substringAfter('/', entry.name)
                            if (name.isNotBlank()) {
                                val out = File(temp, name)
                                if (entry.isDirectory) out.mkdirs() else {
                                    out.parentFile?.mkdirs()
                                    FileOutputStream(out).use { stream -> zis.copyTo(stream) }
                                }
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                    val target = OfflineSpeechEngine.modelDirectory(this)
                    if (target.exists()) target.deleteRecursively()
                    if (!temp.renameTo(target)) throw IllegalStateException("Model dosyaları yerleştirilemedi.")
                    zip.delete()
                    handler.post { progress.progress = 100; status.text = "Türkçe çevrimdışı ses modeli hazır."; OfflineSpeechEngine.initialize(this, {}, { status.text = it }) }
                } catch (e: Exception) {
                    handler.post { status.text = "Ses modeli indirilemedi: ${e.message}" }
                } finally { zip.delete(); temp.deleteRecursively() }
            }.start()
        } else status.text = "Türkçe çevrimdışı ses modeli zaten hazır."
    }

    private fun downloadIstanbulMap() {
        status.text = "İstanbul haritası indirilmeye hazırlanıyor..."
        progress.progress = 0
        try {
            val manager = OfflineManager.getInstance(this)
            val bounds = LatLngBounds.from(41.60, 29.55, 40.70, 28.25)
            val definition = OfflineTilePyramidRegionDefinition(styleUrl, bounds, 7.0, 14.0, 1.0f)
            val metadata = "ahmet-walk-istanbul-asya-avrupa".toByteArray()
            manager.createOfflineRegion(definition, metadata, object : OfflineManager.CreateOfflineRegionCallback {
                override fun onCreate(region: OfflineRegion) {
                    region.setObserver(object : OfflineRegion.OfflineRegionObserver {
                        override fun onStatusChanged(value: OfflineRegionStatus) {
                            val total = value.requiredResourceCount
                            val done = value.completedResourceCount
                            val pct = if (total > 0) (done * 100 / total).toInt().coerceIn(0,100) else 0
                            progress.progress = pct
                            status.text = if (value.isComplete) {
                                region.setDownloadState(OfflineRegion.STATE_INACTIVE)
                                "İstanbul haritası indirildi. ${value.completedTileCount} harita karosu hazır."
                            } else "İstanbul haritası indiriliyor: %$pct ($done kaynak)"
                        }
                        override fun onError(error: org.maplibre.android.offline.OfflineRegionError) {
                            status.text = "Harita indirme hatası: ${error.message}"
                        }
                        override fun mapboxTileCountLimitExceeded(limit: Long) {
                            status.text = "Harita indirme sınırına ulaşıldı: $limit"
                        }
                    })
                    region.setDownloadState(OfflineRegion.STATE_ACTIVE)
                    status.text = "İstanbul haritası indiriliyor. Wi-Fi kullanman önerilir."
                }
                override fun onError(error: String) { status.text = "Harita başlatılamadı: $error" }
            })
        } catch (e: Exception) { status.text = "Harita indirme başlatılamadı: ${e.message}" }
    }
}
