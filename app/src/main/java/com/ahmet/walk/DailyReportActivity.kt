package com.ahmet.walk

import android.app.Activity
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.graphics.Color
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object AppContacts {
    const val primaryNumber = "+905425838582"
}

class DailyReportActivity : Activity() {
    private val dayFormat = SimpleDateFormat("dd.MM.yyyy", Locale("tr", "TR"))
    private val dateTimeFormat = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("tr", "TR"))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val tomorrow = today + 24L * 60L * 60L * 1000L
        val records = readArray(prefs.getString("diabetes_records", "[]"))
        val walks = readArray(prefs.getString("walk_history", "[]"))
        val todayWalks = mutableListOf<JSONObject>()
        val todayRecords = mutableListOf<JSONObject>()
        var distance = 0.0
        var duration = 0L
        for (i in 0 until walks.length()) {
            val w = walks.optJSONObject(i) ?: continue
            if (w.optLong("date") in today until tomorrow) {
                todayWalks.add(w)
                distance += w.optDouble("distance_km", 0.0)
                duration += w.optLong("duration_seconds", 0L)
            }
        }
        for (i in 0 until records.length()) {
            val r = records.optJSONObject(i) ?: continue
            if (r.optLong("date") in today until tomorrow) todayRecords.add(r)
        }

        val reportLines = mutableListOf<String>()
        reportLines.add("AHMET WALK - GÜNLÜK SAĞLIK VE YÜRÜYÜŞ RAPORU")
        reportLines.add(dayFormat.format(Date()))
        reportLines.add("")
        reportLines.add("YÜRÜYÜŞ")
        reportLines.add("Bugünkü yürüyüş sayısı: ${todayWalks.size}")
        reportLines.add("Toplam mesafe: %.2f km".format(Locale("tr", "TR"), distance))
        reportLines.add("Toplam süre: ${duration / 3600} sa ${(duration % 3600) / 60} dk")
        if (todayWalks.isEmpty()) reportLines.add("Bugün tamamlanmış yürüyüş kaydı yok.")
        todayWalks.forEachIndexed { index, w ->
            val seconds = w.optLong("duration_seconds")
            reportLines.add("Yürüyüş ${index + 1}: ${dateTimeFormat.format(Date(w.optLong("date")))}")
            reportLines.add("  Mesafe: %.2f km | Süre: %02d:%02d:%02d".format(Locale("tr", "TR"),
                w.optDouble("distance_km"), seconds / 3600, (seconds % 3600) / 60, seconds % 60))
        }
        reportLines.add("")
        reportLines.add("KAN ŞEKERİ VE İNSÜLİN")
        if (todayRecords.isEmpty()) reportLines.add("Bugün kaydedilmiş diyabet ölçümü yok.")
        todayRecords.sortedBy { it.optLong("date") }.forEach { r ->
            reportLines.add("${dateTimeFormat.format(Date(r.optLong("date")))} | ${r.optString("period")}")
            reportLines.add("  Kan şekeri: ${if (r.optDouble("glucose", 0.0) > 0) r.optDouble("glucose").toString() + " mg/dL" else "Kaydedilmedi"} (${r.optString("meal_state")})")
            reportLines.add("  İnsülin: ${if (r.optDouble("units", 0.0) > 0) r.optDouble("units").toString() + " ünite" else "Kaydedilmedi"} | ${r.optString("insulin_type")}")
            if (r.optString("note").isNotBlank()) reportLines.add("  Not: ${r.optString("note")}")
        }
        reportLines.add("")
        reportLines.add("Not: Rapor yalnızca telefonda kayıtlı bilgileri gösterir; tıbbi doz önerisi içermez.")

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 30, 24, 24)
            setBackgroundColor(Color.rgb(241, 246, 243))
        }
        root.addView(TextView(this).apply {
            text = "GÜNLÜK RAPOR VE YEDEK"
            textSize = 21f
            setTextColor(Color.rgb(22, 105, 65))
            setTypeface(null, Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "Her iki dosya da WhatsApp üzerinden 1. sıradaki Ahmet numarasına açılır. WhatsApp içinde son gönderme işlemini sen onaylarsın.\n\n" + reportLines.joinToString("\n")
            textSize = 14f
            setTextColor(Color.DKGRAY)
            setPadding(0, 18, 0, 18)
        })
        root.addView(Button(this).apply {
            text = "📄 Günlük raporu PDF olarak Ahmet’e gönder"
            isAllCaps = false
            setOnClickListener { createAndShareDailyPdf(reportLines) }
        })
        root.addView(Button(this).apply {
            text = "🗂 Tüm geçmişi yedek dosyası olarak gönder"
            isAllCaps = false
            setOnClickListener { createAndShareArchive() }
        })
        root.addView(Button(this).apply {
            text = "Geri dön"
            isAllCaps = false
            setOnClickListener { finish() }
        })
        setContentView(root)
    }

    private fun readArray(value: String?): JSONArray =
        try { JSONArray(value ?: "[]") } catch (_: Exception) { JSONArray() }

    private fun createAndShareDailyPdf(lines: List<String>) {
        try {
            val folder = File(cacheDir, "shared_reports").apply { mkdirs() }
            val file = File(folder, "Ahmet_Walk_Gunluk_Rapor.pdf")
            val document = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 10f }
            val heading = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(22, 105, 65)
                textSize = 16f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            var pageNumber = 0
            var page: PdfDocument.Page? = null
            var canvas: Canvas? = null
            var y = 0f
            fun startPage() {
                page?.let { document.finishPage(it) }
                pageNumber++
                page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                canvas = page!!.canvas
                canvas!!.drawText("AHMET WALK - GUNLUK RAPOR", 36f, 42f, heading)
                canvas!!.drawLine(36f, 55f, 559f, 55f, body)
                y = 78f
            }
            startPage()
            lines.forEach { line ->
                val paint = if (line == "YÜRÜYÜŞ" || line == "KAN ŞEKERİ VE İNSÜLİN") heading else body
                val wrapped = if (line.length <= 88) listOf(line) else line.chunked(88)
                wrapped.forEach { part ->
                    if (y > pageHeight - 45f) startPage()
                    canvas!!.drawText(part, 38f, y, paint)
                    y += if (paint === heading) 20f else 15f
                }
            }
            page?.let { document.finishPage(it) }
            FileOutputStream(file).use { document.writeTo(it) }
            document.close()
            shareFileToAhmet(file, "application/pdf", "Günlük yürüyüş ve sağlık raporu")
        } catch (e: Exception) {
            Toast.makeText(this, "PDF hazırlanamadı: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun createAndShareArchive() {
        try {
            val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
            val archive = JSONObject().apply {
                put("app", "Ahmet Walk")
                put("created_at", System.currentTimeMillis())
                put("walk_history", readArray(prefs.getString("walk_history", "[]")))
                put("diabetes_records", readArray(prefs.getString("diabetes_records", "[]")))
                put("current_route_points", readArray(prefs.getString("route_points", "[]")))
                put("manual_route_points", readArray(prefs.getString("manual_route_points", "[]")))
            }
            val folder = File(cacheDir, "shared_reports").apply { mkdirs() }
            val file = File(folder, "Ahmet_Walk_Tum_Gecmis_Yedek.json")
            file.writeText(archive.toString(2), Charsets.UTF_8)
            shareFileToAhmet(file, "application/json", "Ahmet Walk tüm geçmiş kayıtları yedek dosyası")
        } catch (e: Exception) {
            Toast.makeText(this, "Yedek dosyası hazırlanamadı: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun shareFileToAhmet(file: File, mimeType: String, caption: String) {
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val jid = AppContacts.primaryNumber.filter { it.isDigit() } + "@s.whatsapp.net"
            val send = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                setPackage("com.whatsapp")
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, caption)
                putExtra("jid", jid)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(send)
        } catch (_: Exception) {
            Toast.makeText(this, "WhatsApp açılamadı veya telefonda yüklü değil.", Toast.LENGTH_LONG).show()
        }
    }
}
