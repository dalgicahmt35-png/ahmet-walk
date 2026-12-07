
package com.ahmet.walk

import android.Manifest
import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import kotlin.math.roundToInt
import android.content.Intent
import android.net.Uri
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.app.AlertDialog
import android.app.Dialog
import android.content.pm.PackageManager
import android.widget.*
import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.maplibre.android.MapLibre
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.Style
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource

class MainActivity : Activity() {

    private lateinit var distanceText: TextView
    private lateinit var timeText: TextView
    private lateinit var speedText: TextView
    private lateinit var statusText: TextView
    private lateinit var mapView: MapView
    private lateinit var historyContainer: LinearLayout

    private var mapLibreMap: MapLibreMap? = null
    private var routeSource: GeoJsonSource? = null
    private var selectedRoutePoints = JSONArray()

    private val handler = Handler(Looper.getMainLooper())
    private var isWalking = false
    private var startTime = 0L
    private var textToSpeech: TextToSpeech? = null
    private var speechReady = false
    private var pendingSpeech: String? = null
    private var lastAnnouncedHundredMeters = 0
    private var speechRecognizer: SpeechRecognizer? = null
    private var voiceAssistantActive = false
    private var assistantQuestionIndex = 0
    private val assistantHandler = Handler(Looper.getMainLooper())
    private val assistantPhones = listOf("+905425838582", "+905376414185")
    private val assistantCheckpoints = listOf(60, 105, 135, 165, 180)
    private val assistantQuestionQueue = mutableListOf<String>()
    private var lastAssistantCheckpoint = -1
    private var assistantCurrentQuestion = ""
    private var pendingCallFallback = false
    private var pendingSecondWhatsAppMessage: String? = null

    private val updater = object : Runnable {
        override fun run() {
            updateRouteLine()

            if (!isWalking) return

            val elapsed =
                (SystemClock.elapsedRealtime() - startTime) / 1000
            checkAssistantSchedule(elapsed / 60)

            val hours = elapsed / 3600
            val minutes = (elapsed % 3600) / 60
            val seconds = elapsed % 60

            timeText.text = String.format(
                "%02d:%02d:%02d", hours, minutes, seconds
            )

            val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
            val distanceMeters = prefs.getFloat("distance_m", 0f)
            val distance = distanceMeters / 1000f
            val speed = prefs.getFloat("speed_kmh", 0f)

            distanceText.text = String.format(Locale("tr", "TR"), "%.2f km", distance)
            speedText.text = String.format(Locale("tr", "TR"), "%.1f km/sa", speed)

            val completedHundreds = (distanceMeters / 100f).toInt()
            if (completedHundreds > lastAnnouncedHundredMeters) {
                lastAnnouncedHundredMeters = completedHundreds
                val announcedDistance = completedHundreds * 100
                val estimatedSteps = (announcedDistance / 0.75f).roundToInt()
                speak("Harika! $announcedDistance metre yürüdünüz. Yaklaşık $estimatedSteps adım attınız.")
            }

            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        MapLibre.getInstance(this)

        textToSpeech = TextToSpeech(this) { status ->
            speechReady = status == TextToSpeech.SUCCESS
            if (speechReady) {
                textToSpeech?.language = Locale("tr", "TR")
                pendingSpeech?.let {
                    textToSpeech?.speak(it, TextToSpeech.QUEUE_ADD, null, "ahmet-walk-pending")
                    pendingSpeech = null
                }
            }
        }

        mapView = MapView(this)
        mapView.onCreate(savedInstanceState)

        mapView.getMapAsync { map ->
            mapLibreMap = map

            map.setStyle(
                "https://tiles.openfreemap.org/styles/liberty"
            ) { style ->
                addRouteLayer(style)
                enableMyLocation(style)
                showLatestHistoryRoute()
                updateRouteLine()
            }

            map.cameraPosition = CameraPosition.Builder()
                .target(LatLng(41.0082, 28.9784))
                .zoom(11.0)
                .build()
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(18))
            setBackgroundColor(Color.rgb(241, 246, 243))
        }

        fun makeCard(): LinearLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), Color.rgb(225, 234, 228))
            }
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleBlock = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleBlock.addView(TextView(this).apply {
            text = "AHMET WALK"
            textSize = 24f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.rgb(22, 105, 65))
        })
        titleBlock.addView(TextView(this).apply {
            text = "Yürüyüşünü takip et, güvende kal"
            textSize = 12f
            setTextColor(Color.GRAY)
        })
        header.addView(titleBlock, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(TextView(this).apply {
            text = "AD"
            textSize = 17f
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(Color.rgb(22, 105, 65))
            }
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        layout.addView(header)

        statusText = TextView(this).apply {
            text = "Yürüyüşe hazır!"
            textSize = 13f
            setTextColor(Color.rgb(35, 90, 60))
            setPadding(dp(4), dp(10), dp(4), dp(8))
        }
        layout.addView(statusText)

        val mapCard = makeCard()
        val mapHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        mapHeader.addView(TextView(this).apply {
            text = "CANLI ROTA"
            textSize = 12f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.rgb(70, 90, 78))
        }, LinearLayout.LayoutParams(0, dp(36), 1f))
        mapHeader.addView(TextView(this).apply {
            text = "⛶"
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(22, 105, 65))
            contentDescription = "Haritayı tam ekran aç"
            isClickable = true
            setOnClickListener { showFullscreenRouteMap() }
        }, LinearLayout.LayoutParams(dp(44), dp(36)))
        mapCard.addView(mapHeader)
        mapCard.addView(mapView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(190)
        ))
        layout.addView(mapCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10) })

        distanceText = makeValue("0.00 km")
        timeText = makeValue("00:00:00")
        speedText = makeValue("0.0 km/sa")
        val stats = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun statCard(label: String, value: TextView): LinearLayout {
            val card = makeCard()
            card.addView(TextView(this).apply {
                text = label
                textSize = 10f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(Color.GRAY)
                gravity = Gravity.CENTER
            })
            value.textSize = 20f
            value.setPadding(0, dp(4), 0, 0)
            card.addView(value)
            return card
        }
        stats.addView(statCard("MESAFE", distanceText), LinearLayout.LayoutParams(0, dp(76), 1f).apply { rightMargin = dp(4) })
        stats.addView(statCard("SÜRE", timeText), LinearLayout.LayoutParams(0, dp(76), 1f).apply { leftMargin = dp(4); rightMargin = dp(4) })
        stats.addView(statCard("HIZ", speedText), LinearLayout.LayoutParams(0, dp(76), 1f).apply { leftMargin = dp(4) })
        layout.addView(stats, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10) })

        val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val startButton = Button(this).apply {
            text = "▶ BAŞLAT"
            isAllCaps = false
            setOnClickListener { if (!isWalking) checkPermissionAndStart() }
        }
        val stopButton = Button(this).apply {
            text = "■ BİTİR"
            isAllCaps = false
            setOnClickListener {
                if (isWalking) {
                    val elapsed = ((SystemClock.elapsedRealtime() - startTime) / 1000).coerceAtLeast(0)
                    val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
                    val distanceKm = prefs.getFloat("distance_m", 0f) / 1000f
                    val averageSpeed = prefs.getFloat("speed_kmh", 0f)
                    saveWalkingSession(distanceKm, elapsed, averageSpeed)
                    val finalDistanceMeters = prefs.getFloat("distance_m", 0f)
                    val finalSteps = (finalDistanceMeters / 0.75f).roundToInt()
                    speak("Yürüyüş sona erdi. Toplam %.2f kilometre yürüdünüz. Yaklaşık %d adım attınız.".format(
                        Locale("tr", "TR"), distanceKm, finalSteps
                    ))
                    isWalking = false
                    stopVoiceAssistant()
                    handler.removeCallbacks(updater)
                    updateRouteLine()
                    refreshHistory()
                    stopService(Intent(this@MainActivity, LocationTrackingService::class.java))
                    statusText.text = "Yürüyüş durduruldu."
                }
            }
        }
        controls.addView(startButton, LinearLayout.LayoutParams(0, dp(54), 1f).apply { rightMargin = dp(5) })
        controls.addView(stopButton, LinearLayout.LayoutParams(0, dp(54), 1f).apply { leftMargin = dp(5) })
        layout.addView(controls)

        val emergencyCard = makeCard()
        emergencyCard.addView(TextView(this).apply {
            text = "ACİL YARDIM"
            textSize = 13f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.rgb(175, 35, 35))
            gravity = Gravity.CENTER
        })
        val emergencyButton = Button(this).apply {
            text = "🚨 ACİL DURUM — İLETİŞİME GEÇ"
            textSize = 14f
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(185, 40, 40))
            setOnClickListener { showEmergencyDialog("Hüseyin acil yardım istiyor.") }
        }
        emergencyCard.addView(emergencyButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(52)
        ).apply { topMargin = dp(6) })
        emergencyCard.addView(TextView(this).apply {
            text = "📞 Önce ilk numara; ulaşamazsan ikinci numara. WhatsApp konumu iki kişiye ayrı ayrı gönderilir."
            textSize = 11f
            setTextColor(Color.GRAY)
            setPadding(0, dp(5), 0, 0)
        })
        layout.addView(emergencyCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })

        val healthCard = makeCard()
        healthCard.addView(TextView(this).apply {
            text = "🎙 HÜSEYİN İÇİN SESLİ ASİSTAN"
            textSize = 13f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.rgb(22, 105, 65))
        })
        healthCard.addView(TextView(this).apply {
            text = "Başlangıçta sağlık soruları; 60, 105, 135, 165 ve 180. dakikalarda otomatik kontrol."
            textSize = 11f
            setTextColor(Color.DKGRAY)
            setPadding(0, dp(5), 0, 0)
        })
        layout.addView(healthCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })

        val diabetesCard = makeCard()
        diabetesCard.addView(TextView(this).apply {
            text = "🩺 DİYABET TAKİBİ"
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.rgb(22, 105, 65))
        })
        diabetesCard.addView(TextView(this).apply {
            text = "Sabah, öğle, akşam ve gece kan şekeri ile insülin kayıtlarını tut; geçmişini gör ve PDF olarak paylaş."
            textSize = 12f
            setTextColor(Color.DKGRAY)
            setPadding(0, dp(5), 0, dp(7))
        })
        diabetesCard.addView(Button(this).apply {
            text = "Diyabet Takibini Aç"
            isAllCaps = false
            setOnClickListener {
                startActivity(Intent(this@MainActivity, DiabetesTrackerActivity::class.java))
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50)))
        layout.addView(diabetesCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })

        val historyCard = makeCard()
        historyCard.addView(TextView(this).apply {
            text = "GEÇMİŞ YÜRÜYÜŞLER"
            textSize = 13f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.rgb(22, 105, 65))
            setPadding(0, 0, 0, dp(5))
        })
        historyContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(3), 0, 0)
        }
        historyCard.addView(historyContainer)
        layout.addView(historyCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })
        refreshHistory()

        val scrollView = ScrollView(this)
        scrollView.addView(layout)
        setContentView(scrollView)
        DiabetesReminderScheduler.scheduleDaily(this)
        AutoWalkScheduler.schedule(this)
        guideAutomaticTrackingPermissions()
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 102)
        }
    }


    private fun guideAutomaticTrackingPermissions() {
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            val alarm = getSystemService(ALARM_SERVICE) as android.app.AlarmManager
            if (!alarm.canScheduleExactAlarms()) {
                AlertDialog.Builder(this)
                    .setTitle("Otomatik saat ayarı")
                    .setMessage("06.00 ve 23.30 saatlerine daha yakın çalışması için Ahmet Walk uygulamasına 'Alarmlar ve hatırlatıcılar' izni ver.")
                    .setPositiveButton("Ayarları aç") { _, _ ->
                        try {
                            startActivity(Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
                        } catch (_: Exception) { }
                    }
                    .setNegativeButton("Şimdilik geç", null)
                    .show()
                return
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= 29 &&
            checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            AlertDialog.Builder(this)
                .setTitle("Arka planda konum izni")
                .setMessage("Baban uygulamayı açmayı unutsa da 06.00–23.30 arasında otomatik takip için Uygulama bilgisi > İzinler > Konum bölümünden 'Her zaman izin ver' seçilmelidir.")
                .setPositiveButton("Uygulama ayarlarını aç") { _, _ ->
                    try {
                        startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                    } catch (_: Exception) { }
                }
                .setNegativeButton("Daha sonra", null)
                .show()
        }
    }

    private fun saveWalkingSession(distanceKm: Float, durationSeconds: Long, averageSpeed: Float) {
        val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
        val history = try {
            JSONArray(prefs.getString("walk_history", "[]"))
        } catch (_: Exception) {
            JSONArray()
        }

        val session = JSONObject().apply {
            put("date", System.currentTimeMillis())
            put("distance_km", distanceKm.toDouble())
            put("duration_seconds", durationSeconds)
            put("average_speed", averageSpeed.toDouble())
            // Save a separate copy of this walk's GPS route in its history entry.
            put("route_points", prefs.getString("route_points", "[]"))
        }
        history.put(session)

        // Keep the 30 most recent walks.
        val trimmed = JSONArray()
        val first = (history.length() - 30).coerceAtLeast(0)
        for (i in first until history.length()) {
            trimmed.put(history.getJSONObject(i))
        }
        prefs.edit().putString("walk_history", trimmed.toString()).apply()
    }

    private fun refreshHistory() {
        if (!::historyContainer.isInitialized) return
        historyContainer.removeAllViews()

        val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
        val history = try {
            JSONArray(prefs.getString("walk_history", "[]"))
        } catch (_: Exception) {
            JSONArray()
        }

        if (history.length() == 0) {
            val empty = makeLabel("Henüz kayıtlı yürüyüş yok.")
            historyContainer.addView(empty)
            return
        }

        val dateFormat = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("tr", "TR"))
        val firstVisibleHistory = (history.length() - 4).coerceAtLeast(0)
        for (i in history.length() - 1 downTo firstVisibleHistory) {
            val session = history.optJSONObject(i) ?: continue
            val date = dateFormat.format(Date(session.optLong("date")))
            val distance = session.optDouble("distance_km", 0.0)
            val duration = session.optLong("duration_seconds", 0L)
            val hours = duration / 3600
            val minutes = (duration % 3600) / 60
            val seconds = duration % 60
            val speed = session.optDouble("average_speed", 0.0)

            val item = TextView(this).apply {
                text = "$date\nMesafe: %.2f km   Süre: %02d:%02d:%02d   Hız: %.1f km/sa".format(
                    Locale("tr", "TR"), distance, hours, minutes, seconds, speed
                )
                textSize = 14f
                setTextColor(Color.rgb(45, 65, 50))
                setPadding(dp(12), dp(12), dp(12), dp(12))
                setBackgroundColor(Color.WHITE)
                isClickable = true
                setOnClickListener {
                    showHistoryRoute(session)
                }
            }
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.bottomMargin = dp(8)
            historyContainer.addView(item, params)
        }
    }

    private fun addRouteLayer(style: Style) {
        val emptyGeoJson = """
            {
              "type": "FeatureCollection",
              "features": []
            }
        """.trimIndent()

        val source = GeoJsonSource("route-source", emptyGeoJson)
        style.addSource(source)
        routeSource = source

        val lineLayer = LineLayer(
            "route-line",
            "route-source"
        ).withProperties(
            PropertyFactory.lineColor(Color.BLUE),
            PropertyFactory.lineWidth(5f)
        )

        style.addLayer(lineLayer)
    }

    private fun updateRouteLine() {
        try {
            val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
            val points = JSONArray(prefs.getString("route_points", "[]"))
            if (points.length() >= 2) selectedRoutePoints = JSONArray(points.toString())
            drawRoutePoints(points, false)
        } catch (_: Exception) {
        }
    }

    private fun showLatestHistoryRoute() {
        try {
            val history = JSONArray(getSharedPreferences("AhmetWalk", MODE_PRIVATE).getString("walk_history", "[]"))
            if (history.length() == 0) return
            val latest = history.optJSONObject(history.length() - 1) ?: return
            val points = JSONArray(latest.optString("route_points", "[]"))
            if (points.length() >= 2) {
                selectedRoutePoints = JSONArray(points.toString())
                drawRoutePoints(points, true)
            }
        } catch (_: Exception) {}
    }

    private fun showHistoryRoute(session: JSONObject) {
        try {
            val points = JSONArray(session.optString("route_points", "[]"))
            if (points.length() < 2) {
                statusText.text = "Bu eski yürüyüş için rota kaydı bulunmuyor."
                return
            }
            selectedRoutePoints = JSONArray(points.toString())
            drawRoutePoints(points, true)
            statusText.text = "Seçtiğin yürüyüşün rotası haritada gösteriliyor."
        } catch (_: Exception) {
            statusText.text = "Bu yürüyüşün rotası açılamadı."
        }
    }

    private fun showFullscreenRouteMap() {
        val points = JSONArray(selectedRoutePoints.toString())
        if (points.length() < 2) {
            Toast.makeText(this, "Tam ekran göstermek için önce bir yürüyüş rotası seç.", Toast.LENGTH_SHORT).show()
            return
        }

        val dialog = Dialog(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
        }
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(8), dp(12), dp(8))
            setBackgroundColor(Color.rgb(22, 105, 65))
        }
        toolbar.addView(TextView(this).apply {
            text = "YÜRÜYÜŞ ROTASI"
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        toolbar.addView(TextView(this).apply {
            text = "✕"
            textSize = 26f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            contentDescription = "Haritayı kapat"
            isClickable = true
            setOnClickListener { dialog.dismiss() }
        }, LinearLayout.LayoutParams(dp(48), dp(48)))
        
        val fullscreenMap = MapView(this)
        root.addView(toolbar)
        root.addView(fullscreenMap, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        dialog.setContentView(root)
        dialog.setOnDismissListener {
            fullscreenMap.onPause()
            fullscreenMap.onStop()
            fullscreenMap.onDestroy()
        }
        dialog.show()
        dialog.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )

        fullscreenMap.onCreate(null)
        fullscreenMap.onStart()
        fullscreenMap.onResume()
        fullscreenMap.getMapAsync { map ->
            map.setStyle("https://tiles.openfreemap.org/styles/liberty") { style ->
                val coordinates = JSONArray()
                val boundsBuilder = LatLngBounds.Builder()
                for (i in 0 until points.length()) {
                    val point = points.getJSONObject(i)
                    val latitude = point.getDouble("lat")
                    val longitude = point.getDouble("lon")
                    coordinates.put(JSONArray().apply {
                        put(longitude)
                        put(latitude)
                    })
                    boundsBuilder.include(LatLng(latitude, longitude))
                }

                val geometry = JSONObject().apply {
                    put("type", "LineString")
                    put("coordinates", coordinates)
                }
                val feature = JSONObject().apply {
                    put("type", "Feature")
                    put("geometry", geometry)
                    put("properties", JSONObject())
                }
                val source = GeoJsonSource("fullscreen-route-source", feature.toString())
                style.addSource(source)
                style.addLayer(
                    LineLayer("fullscreen-route-line", "fullscreen-route-source").withProperties(
                        PropertyFactory.lineColor(Color.BLUE),
                        PropertyFactory.lineWidth(6f)
                    )
                )
                map.animateCamera(
                    CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), dp(56)),
                    500
                )
            }
        }
    }

    private fun drawRoutePoints(points: JSONArray, moveCamera: Boolean) {
        val source = routeSource ?: return
        if (points.length() < 2) return

        try {
            val coordinates = JSONArray()
            for (i in 0 until points.length()) {
                val point = points.getJSONObject(i)
                coordinates.put(JSONArray().apply {
                    put(point.getDouble("lon"))
                    put(point.getDouble("lat"))
                })
            }

            val geometry = JSONObject().apply {
                put("type", "LineString")
                put("coordinates", coordinates)
            }
            val feature = JSONObject().apply {
                put("type", "Feature")
                put("geometry", geometry)
                put("properties", JSONObject())
            }
            source.setGeoJson(feature.toString())

            if (moveCamera) {
                val boundsBuilder = LatLngBounds.Builder()
                for (i in 0 until points.length()) {
                    val point = points.getJSONObject(i)
                    boundsBuilder.include(LatLng(point.getDouble("lat"), point.getDouble("lon")))
                }
                val bounds = boundsBuilder.build()
                mapLibreMap?.let { map ->
                    map.animateCamera(
                        CameraUpdateFactory.newLatLngBounds(bounds, dp(42)),
                        500
                    )
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun enableMyLocation(style: Style) {
        val fine = checkSelfPermission(
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val coarse = checkSelfPermission(
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!fine && !coarse) return

        try {
            val component = mapLibreMap?.locationComponent ?: return

            if (!component.isLocationComponentActivated) {
                val options =
                    LocationComponentActivationOptions
                        .builder(this, style)
                        .useDefaultLocationEngine(true)
                        .build()

                component.activateLocationComponent(options)
            }

            component.isLocationComponentEnabled = true
            component.renderMode = RenderMode.NORMAL
            component.cameraMode = CameraMode.TRACKING

        } catch (e: Exception) {
            statusText.text = "Konum hatası: ${e.message}"
        }
    }

    private fun speak(message: String) {
        if (speechReady) {
            textToSpeech?.speak(message, TextToSpeech.QUEUE_ADD, null, "ahmet-walk-${System.currentTimeMillis()}")
        } else {
            pendingSpeech = message
        }
    }


    private fun startVoiceAssistant() {
        if (!isWalking) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 101)
            statusText.text = "Sesli asistan için mikrofon izni bekleniyor."
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            statusText.text = "Bu telefonda konuşma tanıma hizmeti bulunamadı."
            speak("Sesli asistan bu telefonda kullanılamıyor.")
            return
        }
        try {
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
            speechRecognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    statusText.text = "Sesli asistan aktif — Hüseyin'i dinliyorum."
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {
                    if (voiceAssistantActive && isWalking) {
                        assistantHandler.postDelayed({ startListeningForAnswer() }, 1500)
                    }
                }
                override fun onResults(results: Bundle?) {
                    val words = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    handleAssistantAnswer(words?.firstOrNull().orEmpty())
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            voiceAssistantActive = true
            lastAssistantCheckpoint = 0
            assistantQuestionQueue.clear()
            assistantHandler.postDelayed({ beginHealthCheck(0) }, 1800)
        } catch (e: Exception) {
            statusText.text = "Sesli asistan başlatılamadı: ${e.message}"
        }
    }

    private fun checkAssistantSchedule(elapsedMinutes: Long) {
        if (!voiceAssistantActive || !isWalking) return
        for (minute in assistantCheckpoints) {
            if (elapsedMinutes >= minute.toLong() && lastAssistantCheckpoint < minute) {
                lastAssistantCheckpoint = minute
                if (assistantQuestionQueue.isEmpty()) beginHealthCheck(minute)
                else assistantHandler.postDelayed({ beginHealthCheck(minute) }, 8000)
                break
            }
        }
    }

    private fun beginHealthCheck(minute: Int) {
        if (!voiceAssistantActive || !isWalking) return
        if (minute == 60) {
            assistantQuestionQueue.add("Hüseyin, şu anda kendini nasıl hissediyorsun? Baş dönmesi, titreme, terleme veya halsizlik var mı?")
        } else if (minute == 0) {
            assistantQuestionQueue.addAll(listOf(
                "Hüseyin, yürüyüşe başlamadan önce bu sabah kan şekerin kaç çıktı?",
                "Sabah kaç ünite insülin yaptın?",
                "Yanında hurma, kesme şeker veya meyve suyu gibi şekerli bir yiyecek ya da içecek var mı?",
                "Kendini şu anda nasıl hissediyorsun?"
            ))
        } else {
            assistantQuestionQueue.addAll(listOf(
                "Hüseyin, şu anda kendini nasıl hissediyorsun? Baş dönmesi, titreme, terleme veya halsizlik var mı?",
                "Kan şekerini ölçebildiysen şu an kaç çıktı?",
                "Bu sabah kaç ünite insülin yaptın?",
                "Yanında hızlıca tüketebileceğin şekerli bir yiyecek veya meyve suyu var mı?"
            ))
        }
        askNextAssistantQuestion()
    }

    private fun askNextAssistantQuestion() {
        if (!voiceAssistantActive || !isWalking) return
        if (assistantQuestionQueue.isEmpty()) {
            statusText.text = "Sağlık kontrolü tamamlandı."
            return
        }
        val question = assistantQuestionQueue.removeAt(0)
        assistantCurrentQuestion = question
        statusText.text = "Asistan soruyor: $question"
        if (speechReady) textToSpeech?.speak(question, TextToSpeech.QUEUE_FLUSH, null, "health-question")
        val waitMs = (question.length * 65L + 1300L).coerceAtLeast(3500L)
        assistantHandler.postDelayed({ startListeningForAnswer() }, waitMs)
    }

    private fun startListeningForAnswer() {
        if (!voiceAssistantActive || !isWalking) return
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            speechRecognizer?.startListening(intent)
        } catch (_: Exception) {
            assistantHandler.postDelayed({ startListeningForAnswer() }, 1500)
        }
    }

    private fun handleAssistantAnswer(answer: String) {
        if (!voiceAssistantActive || !isWalking) return
        val cleanAnswer = answer.trim()
        val normalized = cleanAnswer.lowercase(Locale("tr", "TR"))
        if (cleanAnswer.isBlank()) {
            statusText.text = "Yanıt anlaşılmadı; soru tekrar sorulacak."
            assistantQuestionQueue.add(0, assistantCurrentQuestion)
            assistantHandler.postDelayed({ askNextAssistantQuestion() }, 700)
            return
        }

        statusText.text = "Hüseyin'in yanıtı alındı."
        val emergencyWords = listOf(
            "kötü hissediyorum", "kendimi kötü", "iyi hissetmiyorum", "iyi değilim", "çok kötüyüm",
            "başım dönüyor", "baş dönmesi", "bayıl", "fenalaştım", "çok halsiz", "titriyorum",
            "soğuk ter", "yardım edin", "yardım et", "gözüm kararıyor", "şekerim düştü", "hipoglisemi"
        )
        val positiveSymptomAnswer = assistantCurrentQuestion.contains("baş dönmesi") &&
            normalized in listOf("evet", "evet var", "var", "biraz", "çok", "hepsi var")
        if (emergencyWords.any { normalized.contains(it) } || positiveSymptomAnswer) {
            stopVoiceAssistant()
            speak("Hüseyin, yürüyüşü hemen durdur ve güvenli bir yere otur. Bilincin açık ve rahatça yutabiliyorsan kendi sağlık planındaki hızlı etkili şekeri kullan. Bilincin bulanıksa veya yutamıyorsan ağızdan yiyecek ya da içecek alma. Belirtiler ağırsa veya geçmiyorsa 112'yi ara. Acil iletişim ekranı açılıyor.")
            assistantHandler.postDelayed({
                showEmergencyDialog("Hüseyin kendisini iyi hissetmediğini söyledi.")
            }, 5000)
            return
        }

        val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
        val key = when {
            assistantCurrentQuestion.contains("kan şekerin kaç çıktı") -> "morning_glucose"
            assistantCurrentQuestion.contains("kaç ünite insülin") -> "morning_insulin_units"
            assistantCurrentQuestion.contains("şekerli bir yiyecek") -> "fast_sugar_available"
            assistantCurrentQuestion.contains("ölçebildiysen") -> "current_glucose"
            assistantCurrentQuestion.contains("nasıl hissediyorsun") -> "wellbeing"
            else -> "other_answer"
        }
        prefs.edit()
            .putString(key, cleanAnswer)
            .putLong(key + "_time", System.currentTimeMillis())
            .apply()

        // Walk-start voice answers must also appear in the diabetes history.
        if (key == "morning_insulin_units") {
            saveMorningVoiceRecord(prefs.getString("morning_glucose", "").orEmpty(), cleanAnswer)
        }

        val reply = when {
            key == "morning_glucose" || key == "current_glucose" ->
                "Kan şekeri yanıtını not ettim: $cleanAnswer. Ölçüm sonucunu kendi doktorunun belirlediği plana göre değerlendir; ben insülin dozu veya tedavi kararı veremem."
            key == "morning_insulin_units" ->
                "Sabah insülin miktarını not ettim: $cleanAnswer. İnsülin dozunu değiştirme; doktorunun verdiği plana uy."
            key == "fast_sugar_available" && listOf("hayır", "yok", "yanımda değil").any { normalized.contains(it) } ->
                "Yanında hızlı şeker olmadığını not ettim. Yürüyüşe devam etmeden önce güvenli şekilde hızlı etkili şeker temin et ve sağlık ekibinin önerdiği hazırlık planına uy."
            key == "fast_sugar_available" ->
                "Yanında şekerli yiyecek veya içecek olduğunu not ettim. Gerektiğinde kendi sağlık planına göre kullan."
            key == "wellbeing" ->
                if (listOf("iyiyim", "iyi", "normal", "gayet iyi", "sorun yok").any { normalized.contains(it) })
                    "İyi hissetmene sevindim Hüseyin. Kendini takip etmeye devam et; herhangi bir belirti olursa hemen söyle."
                else
                    "Nasıl hissettiğini not ettim Hüseyin. Bir rahatsızlık başlarsa yürüyüşü durdurup güvenli bir yere otur ve yardım iste."
            else -> "Cevabını not ettim Hüseyin. Teşekkür ederim."
        }
        statusText.text = "Asistan: $reply"
        if (speechReady) textToSpeech?.speak(reply, TextToSpeech.QUEUE_FLUSH, null, "health-reply")
        val waitMs = (reply.length * 55L + 900L).coerceAtLeast(2200L)
        assistantHandler.postDelayed({ askNextAssistantQuestion() }, waitMs)
    }

    private fun saveMorningVoiceRecord(glucoseText: String, unitsText: String) {
        val numberPattern = Regex("\\d+(?:[.,]\\d+)?")
        val glucose = numberPattern.find(glucoseText)?.value?.replace(',', '.')?.toDoubleOrNull()
        val units = numberPattern.find(unitsText)?.value?.replace(',', '.')?.toDoubleOrNull()
        val noteParts = mutableListOf("Yürüyüş öncesi sesli kayıt")
        if (glucose == null) noteParts.add("Kan şekeri yanıtı: $glucoseText")
        if (units == null) noteParts.add("İnsülin yanıtı: $unitsText")

        val now = System.currentTimeMillis()
        val calendar = java.util.Calendar.getInstance().apply {
            timeInMillis = now
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val startOfDay = calendar.timeInMillis
        val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
        val all = try { org.json.JSONArray(prefs.getString("diabetes_records", "[]")) }
                  catch (_: Exception) { org.json.JSONArray() }
        val kept = org.json.JSONArray()
        for (i in 0 until all.length()) {
            val old = all.optJSONObject(i) ?: continue
            val oldDate = old.optLong("date")
            val sameDay = oldDate >= startOfDay && oldDate < startOfDay + 24L * 60L * 60L * 1000L
            if (!(sameDay && old.optString("period") == "Sabah" && old.optString("source") == "voice")) {
                kept.put(old)
            }
        }
        kept.put(org.json.JSONObject().apply {
            put("id", now)
            put("date", now)
            put("period", "Sabah")
            put("glucose", glucose ?: 0.0)
            put("glucose_unit", "mg/dL")
            put("meal_state", "Açlık ölçümü")
            put("insulin_type", "Sesli kayıt")
            put("units", units ?: 0.0)
            put("note", noteParts.joinToString(" | "))
            put("source", "voice")
        })
        val saved = prefs.edit().putString("diabetes_records", kept.toString()).commit()
        if (!saved) {
            statusText.text = "Sabah yanıtları alındı ancak diyabet geçmişine yazılamadı."
        }
    }

    private fun stopVoiceAssistant() {
        voiceAssistantActive = false
        assistantQuestionQueue.clear()
        assistantHandler.removeCallbacksAndMessages(null)
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {}
        speechRecognizer = null
    }

    private fun showEmergencyDialog(reason: String) {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            try {
                val cancellation = CancellationTokenSource()
                LocationServices.getFusedLocationProviderClient(this)
                    .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cancellation.token)
                    .addOnSuccessListener { location ->
                        val url = if (location != null) "https://maps.google.com/?q=${location.latitude},${location.longitude}" else getCurrentLocationUrl()
                        showEmergencyActions(reason, url)
                    }
                    .addOnFailureListener { showEmergencyActions(reason, getCurrentLocationUrl()) }
                return
            } catch (_: Exception) {}
        }
        showEmergencyActions(reason, getCurrentLocationUrl())
    }

    private fun showEmergencyActions(reason: String, locationUrl: String) {
        val message = buildString {
            append("Hüseyin kendisini iyi hissetmiyor. Lütfen hemen kendisiyle iletişime geçin. ")
            append(reason)
            append("\nKonum bağlantısı: ")
            append(locationUrl.ifBlank { "GPS konumu henüz alınamadı." })
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(8))
        }
        panel.addView(TextView(this).apply {
            text = "$reason\n\nAcil durumda Ahmet'i veya Hasan'ı arayabilir, konumunu WhatsApp üzerinden ikisine sırayla gönderebilirsin."
            textSize = 15f
            setTextColor(Color.DKGRAY)
            setPadding(0, 0, 0, dp(12))
        })
        val contactNames = listOf("Ahmet'i ara", "Hasan'ı ara")
        assistantPhones.forEachIndexed { index, phone ->
            val callButton = Button(this).apply {
                text = contactNames[index]
                isAllCaps = false
                textSize = 18f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(Color.WHITE)
                compoundDrawablePadding = dp(12)
                setCompoundDrawablesWithIntrinsicBounds(android.R.drawable.sym_action_call, 0, 0, 0)
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(Color.rgb(25, 105, 190))
                    cornerRadius = dp(14).toFloat()
                }
                setOnClickListener {
                    if (index == 0) openFirstEmergencyCall() else openDialer(phone)
                }
            }
            panel.addView(callButton, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(66)
            ).apply { bottomMargin = dp(9) })
        }
        val whatsappBothButton = Button(this).apply {
            text = "Ahmet'e ve Hasan'a konum gönder"
            isAllCaps = false
            textSize = 17f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
            compoundDrawablePadding = dp(10)
            try {
                val whatsappIcon = packageManager.getApplicationIcon("com.whatsapp")
                setCompoundDrawablesWithIntrinsicBounds(whatsappIcon, null, null, null)
            } catch (_: Exception) {
                setCompoundDrawablesWithIntrinsicBounds(android.R.drawable.ic_menu_share, 0, 0, 0)
            }
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(28, 145, 75))
                cornerRadius = dp(14).toFloat()
            }
            setOnClickListener { openWhatsAppToBoth(message) }
        }
        panel.addView(whatsappBothButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(70)
        ).apply { topMargin = dp(5) })
        AlertDialog.Builder(this)
            .setTitle("🚨 ACİL DURUM")
            .setView(panel)
            .setNegativeButton("Kapat", null)
            .show()
    }

    private fun getCurrentLocationUrl(): String {
        return try {
            val points = JSONArray(getSharedPreferences("AhmetWalk", MODE_PRIVATE).getString("route_points", "[]"))
            if (points.length() > 0) {
                val last = points.getJSONObject(points.length() - 1)
                "https://maps.google.com/?q=${last.getDouble("lat")},${last.getDouble("lon")}"
            } else ""
        } catch (_: Exception) { "" }
    }

    private fun openDialer(phone: String) {
        try {
            startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")))
        } catch (_: Exception) {
            Toast.makeText(this, "Telefon uygulaması açılamadı.", Toast.LENGTH_LONG).show()
        }
    }

    private fun openFirstEmergencyCall() {
        pendingCallFallback = true
        openDialer(assistantPhones[0])
    }

    private fun openWhatsAppToBoth(message: String) {
        pendingSecondWhatsAppMessage = message
        openWhatsApp(assistantPhones[0], message)
    }

    private fun openWhatsApp(phone: String, message: String) {
        try {
            val url = "https://wa.me/${phone.replace("+", "")}?text=${Uri.encode(message)}"
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            pendingSecondWhatsAppMessage = null
            Toast.makeText(this, "WhatsApp açılamadı.", Toast.LENGTH_LONG).show()
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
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
            mapLibreMap?.getStyle { style ->
                enableMyLocation(style)
            }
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
        try {
            val intent = Intent(
                this,
                LocationTrackingService::class.java
            )

            startForegroundService(intent)

            startTime = SystemClock.elapsedRealtime()
            isWalking = true
            lastAnnouncedHundredMeters = 0

            speak("Yürüyüş başlatıldı. İyi yürüyüşler!")
            startVoiceAssistant()
            statusText.text = "GPS takip başladı!"
            handler.removeCallbacks(updater)
            handler.post(updater)

        } catch (e: Exception) {
            statusText.text = "Başlatma hatası: ${e.message}"
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode, permissions, grantResults
        )

        if (requestCode == 101) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED && isWalking) {
                startVoiceAssistant()
            } else {
                statusText.text = "Mikrofon izni verilmedi. Sesli asistan kapalı."
            }
            return
        }

        if (requestCode == 100 &&
            grantResults.any {
                it == PackageManager.PERMISSION_GRANTED
            }) {

            mapLibreMap?.getStyle { style ->
                enableMyLocation(style)
            }

            checkPermissionAndStart()
        } else {
            statusText.text = "Konum izni verilmedi."
        }
    }

    override fun onStart() {
        super.onStart()
        mapView.onStart()
    }

    override fun onResume() {
        super.onResume()
        mapView.onResume()
        if (pendingCallFallback) {
            pendingCallFallback = false
            AlertDialog.Builder(this)
                .setTitle("İlk numaraya ulaşabildin mi?")
                .setMessage("Ulaşamadıysan ikinci acil kişiyi arayabilirsin.")
                .setPositiveButton("İkinci kişiyi ara") { _, _ -> openDialer(assistantPhones[1]) }
                .setNegativeButton("Ulaştım", null)
                .show()
        }
        val secondMessage = pendingSecondWhatsAppMessage
        if (secondMessage != null) {
            pendingSecondWhatsAppMessage = null
            AlertDialog.Builder(this)
                .setTitle("İkinci kişiye de gönderilsin mi?")
                .setMessage("İlk WhatsApp görüşmesine mesajı gönderdiysen ikinci numaraya da aynı konum mesajını açabilirsin. Gönder düğmesine WhatsApp içinde sen basmalısın.")
                .setPositiveButton("İkinci WhatsApp'ı aç") { _, _ -> openWhatsApp(assistantPhones[1], secondMessage) }
                .setNegativeButton("Şimdi değil", null)
                .show()
        }
    }

    override fun onPause() {
        mapView.onPause()
        super.onPause()
    }

    override fun onStop() {
        mapView.onStop()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        mapView.onSaveInstanceState(outState)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        mapView.onLowMemory()
    }

    override fun onDestroy() {
        handler.removeCallbacks(updater)
        stopVoiceAssistant()
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        mapView.onDestroy()
        super.onDestroy()
    }
}
