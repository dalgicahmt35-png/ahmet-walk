package com.ahmet.walk

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class HomeActivity : Activity() {
    private val navy = Color.rgb(15, 31, 52)
    private val teal = Color.rgb(18, 145, 137)
    private val ink = Color.rgb(32, 48, 66)
    private val muted = Color.rgb(105, 122, 139)
    private val canvas = Color.rgb(244, 247, 250)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Hatırlatmaları ve 06.00–23.30 otomatik takip alarmlarını ilk açılışta kur.
        DiabetesReminderScheduler.scheduleDaily(this)
        AutoWalkScheduler.schedule(this)
        buildDashboard()
    }

    private fun buildDashboard() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(28))
            setBackgroundColor(canvas)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val heading = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        heading.addView(label("HÜSEYİN AMCA", 24f, Color.WHITE, true))
        heading.addView(label("Akıllı yaşam asistanı", 13f, Color.rgb(197, 218, 229), false))
        header.addView(heading, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(TextView(this).apply {
            text = "HA"
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(teal)
            }
        }, LinearLayout.LayoutParams(dp(48), dp(48)))
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(20))
            background = rounded(navy, 24)
        }
        hero.addView(header)
        val welcome = label("Merhaba Hüseyin Amca", 21f, Color.WHITE, true)
        welcome.setPadding(0, dp(24), 0, dp(5))
        hero.addView(welcome)
        hero.addView(label("Bugün sağlığını ve günlük hareketlerini birlikte takip edelim.", 14f, Color.rgb(211, 224, 235), false))
        val assistantButton = Button(this).apply {
            text = "🎙  ASİSTAN DOKTOR İLE KONUŞ"
            isAllCaps = false
            textSize = 14f
            setTextColor(Color.WHITE)
            background = rounded(teal, 16)
            setOnClickListener { startActivity(Intent(this@HomeActivity, VoiceDiabetesEntryActivity::class.java)) }
        }
        hero.addView(assistantButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(58)).apply { topMargin = dp(18) })
        root.addView(hero)

        val section = label("GÜNLÜK TAKİP", 13f, muted, true)
        section.setPadding(dp(2), dp(22), 0, dp(10))
        root.addView(section)

        val health = featureCard(
            "🩺",
            "Şeker ve sağlık kayıtları",
            "Kan şekeri, açlık-tokluk ve insülin geçmişi",
            "ÖLÇÜMLERİ AÇ"
        ) { startActivity(Intent(this, DiabetesTrackerActivity::class.java)) }
        root.addView(health, cardParams())

        val location = featureCard(
            "📍",
            "Konum ve yürüyüş",
            "Günlük rota, mesafe ve hareket geçmişi · 06.00–23.30",
            "ROTAYI GÖR"
        ) { startActivity(Intent(this, MainActivity::class.java)) }
        root.addView(location, cardParams())

        val family = featureCard(
            "💬",
            "Ahmet ile sesli iletişim",
            "Ahmet'ten sesli mesajlar ve Hüseyin Amca'nın cevapları",
            "MESAJLARI AÇ"
        ) { startActivity(Intent(this, FamilyVoiceActivity::class.java)) }
        root.addView(family, cardParams())

        val note = TextView(this).apply {
            text = "Gizlilik: Sağlık ve konum kayıtları bu telefonda tutulur. Aileyle uzaktan mesajlaşma bağlantısı henüz kurulmadı."
            textSize = 12f
            setTextColor(muted)
            setPadding(dp(4), dp(12), dp(4), 0)
        }
        root.addView(note)
        setContentView(ScrollView(this).apply {
            clipToPadding = false
            addView(root)
        })
    }

    private fun featureCard(icon: String, title: String, subtitle: String, action: String, onClick: () -> Unit): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(15), dp(16), dp(14))
            background = rounded(Color.WHITE, 20, Color.rgb(228, 234, 240))
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(TextView(this).apply {
            text = icon
            textSize = 25f
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(235, 246, 246), 14)
        }, LinearLayout.LayoutParams(dp(52), dp(52)))
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        texts.addView(label(title, 16f, ink, true))
        texts.addView(label(subtitle, 12f, muted, false).apply { setPadding(0, dp(4), 0, 0) })
        top.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(top)
        card.addView(Button(this).apply {
            text = action
            isAllCaps = false
            textSize = 13f
            setTextColor(teal)
            background = rounded(Color.rgb(232, 246, 245), 12)
            setOnClickListener { onClick() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)).apply { topMargin = dp(12) })
        return card
    }

    private fun cardParams() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        bottomMargin = dp(10)
    }

    private fun label(value: String, size: Float, color: Int, bold: Boolean) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun rounded(color: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        stroke?.let { setStroke(dp(1), it) }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
