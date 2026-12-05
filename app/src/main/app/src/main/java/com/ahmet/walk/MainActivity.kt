
package com.ahmet.walk

import android.Manifest
import android.app.Activity
import android.os.Bundle
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.*
import android.graphics.Color
import android.view.Gravity

class MainActivity : Activity() {

    private lateinit var status: TextView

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
            textSize = 19f
            gravity = Gravity.CENTER
        }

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
                    Intent(this@MainActivity,
                    LocationTrackingService::class.java)
                )
                status.text = "Yürüyüş durduruldu."
            }
        }

        layout.addView(title)
        layout.addView(status)
        layout.addView(startButton)
        layout.addView(stopButton)

        setContentView(layout)
    }

    private fun checkPermissionAndStart() {
        val fine = checkSelfPermission(
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val coarse = checkSelfPermission(
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (fine || coarse) {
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
        val intent = Intent(
            this,
            LocationTrackingService::class.java
        )

        startForegroundService(intent)
        status.text = "GPS takip başladı!"
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode, permissions, grantResults
        )

        if (requestCode == 100 &&
            grantResults.any {
                it == PackageManager.PERMISSION_GRANTED
            }) {
            startWalking()
        } else {
            status.text = "Konum izni verilmedi."
        }
    }
}
