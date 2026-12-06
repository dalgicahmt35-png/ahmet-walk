
package com.ahmet.walk

import android.Manifest
import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.*
import android.graphics.Color
import android.view.Gravity

class MainActivity : Activity() {

    private lateinit var distanceText: TextView
    private lateinit var timeText: TextView
    private lateinit var speedText: TextView
    private lateinit var statusText: TextView

    private val handler = Handler(Looper.getMainLooper())

    private val updater = object : Runnable {
        override fun run() {
            val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)

            val distance = prefs.getFloat("distance_m", 0f) / 1000f
            val seconds = prefs.getLong("elapsed_seconds", 0L)
            val speed = prefs.getFloat("speed_kmh", 0f)

            distanceText.text = String.format("%.2f km", distance)

            val hours = seconds / 3600
            val minutes = (seconds % 3600) / 60
            val secs = seconds % 60

            timeText.text = String.format("%02d:%02d:%02d", hours, minutes, secs)
            speedText.text = String.format("%.1f km/sa", speed)

            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(25, 30, 25, 30)
            setBackgroundColor(Color.rgb(245, 248, 245))
        }

        val title = TextView(this).apply {
            text = "🚶 AHMET WALK"
            textSize = 30f
            setTextColor(Color.rgb(25, 110, 65))
            gravity = Gravity.CENTER
        }

        statusText = TextView(this).apply {
            text = "Yürüyüşe hazır!"
            textSize = 18f
            gravity = Gravity.CENTER
        }

        distanceText = makeValue("0.00 km")
        timeText = makeValue("00:00:00")
        speedText = makeValue("0.0 km/sa")

        val startButton = Button(this).apply {
            text = "YÜRÜYÜŞÜ BAŞLAT"
            setOnClickListener {
                checkPermissionAndStart()
            }
        }

        val stopButton = Button(this).apply {
            text = "YÜRÜYÜŞÜ BİTİR"
            setOnClickListener {
                stopService(
                    Intent(this@MainActivity, LocationTrackingService::class.java)
                )
                statusText.text = "Yürüyüş durduruldu."
            }
        }

        layout.addView(title)
        layout.addView(statusText)
        layout.addView(makeLabel("MESAFE"))
        layout.addView(distanceText)
        layout.addView(makeLabel("SÜRE"))
        layout.addView(timeText)
        layout.addView(makeLabel("ORTALAMA HIZ"))
        layout.addView(speedText)
        layout.addView(startButton)
        layout.addView(stopButton)

        setContentView(layout)
    }

    private fun makeLabel(value: String): TextView {
        return TextView(this).apply {
            text = value
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.DKGRAY)
        }
    }

    private fun makeValue(value: String): TextView {
        return TextView(this).apply {
            text = value
            textSize = 27f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(25, 110, 65))
            setPadding(0, 5, 0, 15)
        }
    }

    private fun checkPermissionAndStart() {
        val fine = checkSelfPermission(
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (fine) {
            startWalking()
        } else {
            requestPermissions(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ), 100
            )
        }
    }

    private fun startWalking() {
        val intent = Intent(this, LocationTrackingService::class.java)
        startForegroundService(intent)
        statusText.text = "GPS takip başladı!"
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)

        if (requestCode == 100 &&
            grantResults.any { it == PackageManager.PERMISSION_GRANTED }) {
            checkPermissionAndStart()
        } else {
            statusText.text = "Konum izni verilmedi."
        }
    }

    override fun onResume() {
        super.onResume()
        handler.post(updater)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(updater)
    }
}
