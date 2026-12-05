
package com.ahmet.walk

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import com.google.android.gms.location.*

class LocationTrackingService : Service() {

    private lateinit var client: FusedLocationProviderClient
    private lateinit var callback: LocationCallback

    private var lastLocation: Location? = null
    private var totalDistance = 0f

    override fun onCreate() {
        super.onCreate()

        client = LocationServices.getFusedLocationProviderClient(this)

        val channel = NotificationChannel(
            "walking_channel",
            "Ahmet Walk GPS",
            NotificationManager.IMPORTANCE_LOW
        )

        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(channel)

        val notification = Notification.Builder(this, "walking_channel")
            .setContentTitle("Ahmet Walk")
            .setContentText("Yürüyüşün takip ediliyor")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .build()

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                1,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } else {
            startForeground(1, notification)
        }

        startTracking()
    }

    private fun startTracking() {
        val request = LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY,
            3000L
        ).setMinUpdateDistanceMeters(3f).build()

        callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                for (location in result.locations) {
                    lastLocation?.let {
                        val distance = it.distanceTo(location)
                        if (distance in 3f..100f) {
                            totalDistance += distance
                        }
                    }
                    lastLocation = location
                }
            }
        }

        try {
            client.requestLocationUpdates(
                request,
                callback,
                Looper.getMainLooper()
            )
        } catch (_: SecurityException) {
        }
    }

    override fun onDestroy() {
        if (::callback.isInitialized) {
            client.removeLocationUpdates(callback)
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
