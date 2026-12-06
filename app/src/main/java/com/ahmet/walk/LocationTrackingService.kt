
package com.ahmet.walk

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.Handler
import android.os.SystemClock
import com.google.android.gms.location.*
import org.json.JSONArray
import org.json.JSONObject

class LocationTrackingService : Service() {

    private lateinit var client: FusedLocationProviderClient
    private lateinit var callback: LocationCallback

    private val handler = Handler(Looper.getMainLooper())

    private var lastLocation: Location? = null
    private var totalDistance = 0f
    private var startTime = 0L

    private val prefs by lazy {
        getSharedPreferences("AhmetWalk", MODE_PRIVATE)
    }

    private fun saveRoutePoint(location: Location) {
        val points = try {
            JSONArray(prefs.getString("route_points", "[]"))
        } catch (_: Exception) {
            JSONArray()
        }

        val point = JSONObject().apply {
            put("lat", location.latitude)
            put("lon", location.longitude)
        }

        points.put(point)

        prefs.edit()
            .putString("route_points", points.toString())
            .apply()

        val update = Intent("com.ahmet.walk.ROUTE_POINT")
        update.setPackage(packageName)
        update.putExtra("latitude", location.latitude)
        update.putExtra("longitude", location.longitude)
        sendBroadcast(update)
    }

    private val timer = object : Runnable {
        override fun run() {
            val elapsed =
                (SystemClock.elapsedRealtime() - startTime) / 1000

            val averageSpeed = if (elapsed > 0) {
                (totalDistance / 1000f) / (elapsed / 3600f)
            } else {
                0f
            }

            prefs.edit()
                .putFloat("distance_m", totalDistance)
                .putLong("elapsed_seconds", elapsed)
                .putFloat("speed_kmh", averageSpeed)
                .apply()

            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate() {
        super.onCreate()

        totalDistance = 0f
        lastLocation = null
        startTime = SystemClock.elapsedRealtime()

        prefs.edit()
            .putFloat("distance_m", 0f)
            .putLong("elapsed_seconds", 0L)
            .putFloat("speed_kmh", 0f)
            .putString("route_points", "[]")
            .apply()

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
        handler.post(timer)
    }

    private fun startTracking() {
        val request = LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY,
            3000L
        ).setMinUpdateDistanceMeters(2f).build()

        callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                for (location in result.locations) {

                    if (!location.hasAccuracy() || location.accuracy > 15f) {
                        continue
                    }

                    val previous = lastLocation

                    if (previous == null) {
                        lastLocation = location
                        saveRoutePoint(location)
                        continue
                    }

                    val distance = previous.distanceTo(location)

                    val seconds =
                        (location.elapsedRealtimeNanos -
                         previous.elapsedRealtimeNanos) / 1_000_000_000f

                    val measuredSpeed = if (location.hasSpeed()) {
                        location.speed
                    } else if (seconds > 0f) {
                        distance / seconds
                    } else {
                        0f
                    }

                    if (distance >= 2f &&
                        distance <= 20f &&
                        measuredSpeed >= 0.6f &&
                        measuredSpeed <= 5f
                    ) {
                        totalDistance += distance
                        lastLocation = location
                        saveRoutePoint(location)
                    }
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
        handler.removeCallbacks(timer)

        if (::callback.isInitialized) {
            client.removeLocationUpdates(callback)
        }

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
