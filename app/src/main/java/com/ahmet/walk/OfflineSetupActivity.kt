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
        if (OfflineSpeechEngine.isInstalled(this)) {
            status.text = "Türkçe çevrimdışı ses modeli zaten hazır."
            progress.progress = 100
            return
        }
        status.text = "Türkçe ses modeli indiriliyor..."
        progress.progress = 0
        Thread {
            val zip = File(cacheDir, "vosk-tr.zip")
            val temp = File(filesDir, "vosk-model-extract")
            var connection: HttpURLConnection? = null
            try {
                connection = (URL("https://alphacephei.com/vosk/models/vosk-model-small-tr-0.3.zip").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 30000
                    readTimeout = 120000
                    instanceFollowRedirects = true
                    requestMethod = "GET"
                    connect()
                }
                val response = connection.responseCode
                if (response !in 200..299) throw IllegalStateException("Sunucu indirme hatası: HTTP $response")
                val total = connection.contentLengthLong
                var done = 0L
                connection.inputStream.use { input ->
                    FileOutputStream(zip).use { output ->
                        val buffer = ByteArray(16384)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            if (count == 0) continue
                            output.write(buffer, 0, count)
                            done += count
                            if (total > 0L) {
                                val pct = ((done * 98L) / total).toInt().coerceIn(0, 98)
                                handler.post {
                                    progress.progress = pct
                                    status.text = "Türkçe model indiriliyor: %$pct"
                                }
                            } else {
                                handler.post { status.text = "Türkçe model indiriliyor: ${done / (1024 * 1024)} MB" }
                            }
                        }
                        output.fd.sync()
                    }
                }
                if (!zip.exists() || zip.length() < 1024L * 1024L) {
                    throw IllegalStateException("İndirilen ZIP dosyası eksik veya çok küçük.")
                }

                handler.post {
                    progress.progress = 99
                    status.text = "İndirme tamamlandı. Model dosyaları açılıyor; bu işlem birkaç dakika sürebilir. Uygulamayı kapatma."
                }
                if (temp.exists()) temp.deleteRecursively()
                if (!temp.mkdirs()) throw IllegalStateException("Geçici model klasörü oluşturulamadı.")

                var extractedFiles = 0
                ZipInputStream(zip.inputStream().buffered()).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        // ZIP'in klasör yapısını aynen koru; arşiv bazen kök klasörlü,
                        // bazen doğrudan am/, conf/ klasörleriyle gelebilir.
                        val out = File(temp, entry.name)
                        val rootPath = temp.canonicalPath + File.separator
                        if (!out.canonicalPath.startsWith(rootPath)) {
                            throw IllegalStateException("Arşivde güvenli olmayan dosya yolu bulundu.")
                        }
                        if (entry.isDirectory) {
                            if (!out.exists() && !out.mkdirs()) throw IllegalStateException("Klasör açılamadı: ${entry.name}")
                        } else {
                            out.parentFile?.mkdirs()
                            FileOutputStream(out).use { stream -> zis.copyTo(stream) }
                            extractedFiles++
                            if (extractedFiles % 8 == 0) {
                                val filesNow = extractedFiles
                                handler.post {
                                    progress.progress = 99
                                    status.text = "Model dosyaları açılıyor... ($filesNow dosya)"
                                }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }

                // Gerçek model kökünü, ZIP içindeki klasör seviyesi ne olursa olsun bul.
                fun findModelRoot(folder: File): File? {
                    val confMarker = File(folder, "conf/model.conf")
                    if (confMarker.isFile) return folder
                    val acousticMarker = File(folder, "am/final.mdl")
                    if (acousticMarker.isFile) return folder
                    val children = folder.listFiles() ?: return null
                    for (child in children) {
                        if (child.isDirectory) {
                            val found = findModelRoot(child)
                            if (found != null) return found
                        }
                    }
                    return null
                }
                val modelRoot = findModelRoot(temp)
                    ?: throw IllegalStateException("ZIP açıldı fakat conf/model.conf veya am/final.mdl dosyası bulunamadı. Açılan dosya sayısı: $extractedFiles")
                val target = OfflineSpeechEngine.modelDirectory(this)
                if (target.exists() && !target.deleteRecursively()) {
                    throw IllegalStateException("Eski model klasörü temizlenemedi.")
                }
                if (modelRoot == temp) {
                    if (!temp.renameTo(target)) throw IllegalStateException("Model dosyaları hedef klasöre taşınamadı.")
                } else {
                    if (!modelRoot.renameTo(target)) throw IllegalStateException("Model klasörü hedef konuma taşınamadı.")
                    temp.deleteRecursively()
                }
                if (!OfflineSpeechEngine.isInstalled(this)) {
                    throw IllegalStateException("Model klasöre taşındı ancak kurulum doğrulaması başarısız.")
                }
                zip.delete()
                handler.post {
                    progress.progress = 100
                    status.text = "Türkçe ses modeli indirildi ve kuruldu. Yükleniyor..."
                    OfflineSpeechEngine.initialize(this, {
                        status.text = "Türkçe çevrimdışı ses modeli hazır."
                    }, {
                        status.text = "Model indirildi ancak açılamadı: $it"
                    })
                }
            } catch (e: Exception) {
                handler.post {
                    status.text = "Ses modeli indirilemedi: ${e.message ?: "Bilinmeyen hata"}. İnternet bağlantısını kontrol edip tekrar deneyin."
                }
            } finally {
                connection?.disconnect()
                zip.delete()
                temp.deleteRecursively()
            }
        }.start()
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
