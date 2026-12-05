
package com.ahmet.walk

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.widget.*

class MainActivity : Activity() {

    private var walking = false
    private var distance = 0.0
    private var seconds = 0

    private lateinit var status: TextView
    private lateinit var distanceText: TextView
    private lateinit var timeText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 35, 28, 35)
            setBackgroundColor(Color.rgb(245, 248, 245))
        }

        val title = TextView(this).apply {
            text = "🚶 AHMET WALK"
            textSize = 30f
            setTextColor(Color.rgb(25, 110, 65))
            gravity = Gravity.CENTER
        }

        status = TextView(this).apply {
            text = "Yürüyüşe hazır!"
            textSize = 18f
            gravity = Gravity.CENTER
        }

        distanceText = TextView(this).apply {
            text = "0.00 KM"
            textSize = 38f
            gravity = Gravity.CENTER
        }

        timeText = TextView(this).apply {
            text = "00:00"
            textSize = 24f
            gravity = Gravity.CENTER
        }

        val startButton = Button(this).apply {
            text = "YÜRÜYÜŞÜ BAŞLAT"
            setOnClickListener {
                walking = !walking
                status.text = if (walking) "Yürüyüş başladı!" else "Yürüyüş durduruldu."
                text = if (walking) "YÜRÜYÜŞÜ BİTİR" else "YENİDEN BAŞLAT"
            }
        }

        layout.addView(title)
        layout.addView(status)
        layout.addView(distanceText)
        layout.addView(timeText)
        layout.addView(startButton)

        setContentView(layout)
    }
}
