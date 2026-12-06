package com.ahmet.walk

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class DailyReportActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val tomorrow = today + 86400000L
        val records = try { JSONArray(prefs.getString("diabetes_records", "[]")) } catch (_: Exception) { JSONArray() }
        val walks = try { JSONArray(prefs.getString("walk_history", "[]")) } catch (_: Exception) { JSONArray() }
        var distance = 0.0
        var duration = 0L
        for (i in 0 until walks.length()) {
            val w = walks.optJSONObject(i) ?: continue
            if (w.optLong("date") in today until tomorrow) {
                distance += w.optDouble("distance_km", 0.0)
                duration += w.optLong("duration_seconds", 0L)
            }
        }
        val latest = mutableMapOf<String, JSONObject>()
        for (i in 0 until records.length()) {
            val r = records.optJSONObject(i) ?: continue
            if (r.optLong("date") !in today until tomorrow) continue
            val meal = r.optString("period")
            val old = latest[meal]
            if (old == null || old.optLong("date") < r.optLong("date")) latest[meal] = r
        }
        val lines = mutableListOf<String>()
        val dayFormat = SimpleDateFormat("dd.MM.yyyy", Locale("tr", "TR"))
        lines.add("AHMET WALK - GÜNLÜK SAĞLIK VE YÜRÜYÜŞ RAPORU")
        lines.add(dayFormat.format(Date()))
        lines.add("")
        lines.add("YÜRÜYÜŞ")
        lines.add("Toplam mesafe: %.2f km".format(Locale("tr", "TR"), distance))
        lines.add("Toplam süre: ${duration / 3600} sa ${(duration % 3600) / 60} dk")
        lines.add("")
        lines.add("KAN ŞEKERİ VE İNSÜLİN")
        listOf("Sabah", "Öğle", "Akşam", "Gece").forEach { meal ->
            val r = latest[meal]
            val fasting = r?.optDouble("glucose_fasting", 0.0)?.takeIf { it > 0 }
                ?: r?.takeIf { it.optString("meal_state").contains("Açlık") }?.optDouble("glucose", 0.0)?.takeIf { it > 0 }
            val post = r?.optDouble("glucose_postmeal", 0.0)?.takeIf { it > 0 }
                ?: r?.takeIf { it.optString("meal_state").contains("Tokluk") }?.optDouble("glucose", 0.0)?.takeIf { it > 0 }
            val units = r?.optDouble("units", 0.0)?.takeIf { it > 0 }
            lines.add("$meal:")
            lines.add("  Aç: ${fasting?.let { it.toString() + " mg/dL" } ?: "Henüz ölçülmedi"}")
            lines.add("  Tok: ${post?.let { it.toString() + " mg/dL" } ?: "Henüz ölçülmedi"}")
            lines.add("  İnsülin: ${units?.let { it.toString() + " ünite" } ?: "Henüz kaydedilmedi"}")
        }
        lines.add("")
        lines.add("Not: Bu rapor yalnızca kaydedilen bilgileri gösterir; tıbbi doz önerisi içermez.")
        val message = lines.joinToString("\n")
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 30, 24, 24)
            setBackgroundColor(Color.rgb(241, 246, 243))
        }
        root.addView(TextView(this).apply {
            text = "23.00 GÜN SONU RAPORU"
            textSize = 21f
            setTextColor(Color.rgb(22, 105, 65))
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = message
            textSize = 15f
            setTextColor(Color.DKGRAY)
            setPadding(0, 18, 0, 18)
        })
        root.addView(Button(this).apply {
            text = "WhatsApp'ta raporu paylaş"
            isAllCaps = false
            setOnClickListener {
                try {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        setPackage("com.whatsapp")
                        putExtra(Intent.EXTRA_TEXT, message)
                    }
                    startActivity(send)
                } catch (_: Exception) {
                    val chooser = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, message)
                    }
                    try { startActivity(Intent.createChooser(chooser, "Günlük raporu paylaş")) }
                    catch (_: Exception) { Toast.makeText(this@DailyReportActivity, "Paylaşım açılamadı.", Toast.LENGTH_LONG).show() }
                }
            }
        })
        setContentView(root)
    }
}
