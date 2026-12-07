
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
    private var sessionStartWallTime = 0L
    private var autoTracking = false
    private var sessionSaved = false
    private var firstStartCommand = true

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
            put("time", location.time)
        }

        points.put(point)

        val editor = prefs.edit().putString("route_points", points.toString())
        if (prefs.getBoolean("manual_walk_active", false)) {
            val manualPoints = try { JSONArray(prefs.getString("manual_route_points", "[]")) } catch (_: Exception) { JSONArray() }
            manualPoints.put(JSONObject(point.toString()))
            editor.putString("manual_route_points", manualPoints.toString())
        }
        editor.apply()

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
            .setContentText("GPS konum kaydı arka planda aktif (06.00–22.00)")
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


    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val restartingAfterProcessDeath = intent == null && prefs.getBoolean("auto_walk_active", false)
        val serviceAlreadyActive = prefs.getBoolean("walk_service_active", false)
        autoTracking = (intent?.getBooleanExtra("auto_tracking", false) ?: false) ||
            autoTracking || prefs.getBoolean("auto_walk_active", false)
        sessionSaved = false

        // A manual walk can begin while the all-day GPS service is already running.
        // Keep the daily route intact instead of resetting its points.
        if (serviceAlreadyActive && !restartingAfterProcessDeath && !firstStartCommand) {
            prefs.edit().putBoolean("walk_service_active", true).apply()
            return START_STICKY
        }

        if (restartingAfterProcessDeath) {
            totalDistance = prefs.getFloat("distance_m", 0f)
            val elapsedSeconds = prefs.getLong("elapsed_seconds", 0L)
            startTime = SystemClock.elapsedRealtime() - elapsedSeconds * 1000L
            sessionStartWallTime = prefs.getLong("active_walk_started_at", System.currentTimeMillis())
            val savedPoints = try { JSONArray(prefs.getString("route_points", "[]")) } catch (_: Exception) { JSONArray() }
            if (savedPoints.length() > 0) {
                val last = savedPoints.optJSONObject(savedPoints.length() - 1)
                if (last != null) {
                    lastLocation = Location("AhmetWalk-restored").apply {
                        latitude = last.optDouble("lat")
                        longitude = last.optDouble("lon")
                        time = last.optLong("time", System.currentTimeMillis())
                        elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
                    }
                }
            }
            prefs.edit().putBoolean("walk_service_active", true).apply()
        } else {
            totalDistance = 0f
            lastLocation = null
            startTime = SystemClock.elapsedRealtime()
            sessionStartWallTime = System.currentTimeMillis()
            prefs.edit()
                .putFloat("distance_m", 0f)
                .putLong("elapsed_seconds", 0L)
                .putFloat("speed_kmh", 0f)
                .putString("route_points", "[]")
                .putLong("active_walk_started_at", sessionStartWallTime)
                .putBoolean("walk_service_active", true)
                .apply()
        }
        firstStartCommand = false
        return START_STICKY
    }

    private fun saveAutomaticSession() {
        if (!autoTracking || sessionSaved || totalDistance <= 0f) return
        sessionSaved = true
        val elapsed = ((SystemClock.elapsedRealtime() - startTime) / 1000L).coerceAtLeast(0L)
        val history = try { JSONArray(prefs.getString("walk_history", "[]")) } catch (_: Exception) { JSONArray() }
        val entry = JSONObject().apply {
            put("date", sessionStartWallTime)
            put("start_time", sessionStartWallTime)
            put("end_time", System.currentTimeMillis())
            put("distance_km", totalDistance / 1000.0)
            put("duration_seconds", elapsed)
            put("average_speed", if (elapsed > 0) (totalDistance / 1000.0) / (elapsed / 3600.0) else 0.0)
            put("route_points", prefs.getString("route_points", "[]"))
            put("automatic", true)
        }
        history.put(entry)
        val trimmed = JSONArray()
        val first = (history.length() - 30).coerceAtLeast(0)
        for (i in first until history.length()) trimmed.put(history.getJSONObject(i))
        prefs.edit().putString("walk_history", trimmed.toString()).commit()
    }

    private fun startTracking() {
        val request = LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY,
            3000L
        ).setMinUpdateDistanceMeters(2f).build()

        callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                for (location in result.locations) {

                    // Telefonun GPS'i yürüyüş sırasında 15 metreden daha düşük doğrulukta
                    // rapor verebilir; 50 metreye kadar olan ölçümleri de değerlendir.
                    if (!location.hasAccuracy() || location.accuracy > 50f) {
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

                    // Yavaş yürüyüşte hız sensörü hatalı veya sıfır gelebilir.
                    // Hareket mesafesine göre kayıt yap; gerçek yürüyüşleri hız filtresiyle eleme.
                    if (distance >= 2f && distance <= 500f) {
                        totalDistance += distance
                        lastLocation = location
                        saveRoutePoint(location)
                    } else if (distance > 500f) {
                        // Ani GPS sıçraması mesafeye eklenmez; sonraki ölçüm yeni konumdan başlar.
                        lastLocation = location
                    } else if (distance < 2f) {
                        lastLocation = location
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
        saveAutomaticSession()
        prefs.edit().putBoolean("walk_service_active", false).apply()
        handler.removeCallbacks(timer)

        if (::callback.isInitialized) {
            client.removeLocationUpdates(callback)
        }

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
