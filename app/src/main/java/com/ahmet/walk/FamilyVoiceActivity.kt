package com.ahmet.walk

import android.app.Activity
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

class FamilyVoiceActivity : Activity() {
    private val teal = Color.rgb(18, 145, 137)
    private val navy = Color.rgb(15, 31, 52)
    private val muted = Color.rgb(105, 122, 139)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(24))
            setBackgroundColor(Color.rgb(244, 247, 250))
        }
        root.addView(TextView(this).apply {
            text = "AİLEDEN SESLİ MESAJLAR"
            textSize = 21f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(navy)
        })
        root.addView(TextView(this).apply {
            text = "Ahmet ve Hüseyin Amca arasında özel sesli iletişim"
            textSize = 13f
            setTextColor(muted)
            setPadding(0, dp(5), 0, dp(16))
        })

        val status = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(24), dp(20), dp(24))
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(22).toFloat()
                setStroke(dp(1), Color.rgb(228, 234, 240))
            }
        }
        status.addView(TextView(this).apply {
            text = "🎙"
            textSize = 38f
        })
        status.addView(TextView(this).apply {
            text = "Sesli mesaj kutusu"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(navy)
            setPadding(0, dp(10), 0, dp(5))
        })
        status.addView(TextView(this).apply {
            text = "Henüz mesaj yok"
            textSize = 14f
            setTextColor(muted)
        })
        root.addView(status)

        val info = TextView(this).apply {
            text = "Bu ekranın tasarımı hazırlandı. Ahmet'in telefonundan ses kaydı gönderilmesi, Hüseyin Amca'nın mesajı dinlemesi ve sesli cevap verebilmesi için iki telefonu birbirine bağlayan güvenli internet sunucusu ve bildirim kurulumu gerekiyor. Bu bağlantı henüz yapılmadı."
            textSize = 14f
            setTextColor(navy)
            setPadding(dp(15), dp(15), dp(15), dp(15))
            background = GradientDrawable().apply {
                setColor(Color.rgb(232, 246, 245))
                cornerRadius = dp(16).toFloat()
            }
        }
        root.addView(info, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(14)
        })
        root.addView(Button(this).apply {
            text = "Ana ekrana dön"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(teal)
                cornerRadius = dp(14).toFloat()
            }
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(54)).apply { topMargin = dp(18) })

        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
