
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
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.Style
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory

class MainActivity : Activity() {

    private lateinit var distanceText: TextView
    private lateinit var timeText: TextView
    private lateinit var speedText: TextView
    private lateinit var statusText: TextView
    private lateinit var mapView: MapView
    private lateinit var historyContainer: LinearLayout

    private var mapLibreMap: MapLibreMap? = null
    private var routeSource: GeoJsonSource? = null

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
    private val assistantPhone = "+905425838582"
    private val assistantQuestions = listOf(
        "Hüseyin, şeker durumun nasıl? Kendini nasıl hissediyorsun?",
        "Sabah insülin iğneni yaptığında kaç ünite yaptın?",
        "Sabah kan şekerin kaç çıkmıştı?",
        "Yanında hurma veya şekerli bir yiyecek var mı?",
        "Baş dönmesi, terleme, titreme veya halsizlik hissediyor musun?"
    )

    private val updater = object : Runnable {
        override fun run() {
            updateRouteLine()

            if (!isWalking) return

            val elapsed =
                (SystemClock.elapsedRealtime() - startTime) / 1000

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
                updateRouteLine()
            }

            map.cameraPosition = CameraPosition.Builder()
                .target(LatLng(41.0082, 28.9784))
                .zoom(11.0)
                .build()
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(20, 15, 20, 15)
            setBackgroundColor(Color.rgb(245, 248, 245))
        }

        val title = TextView(this).apply {
            text = "🚶 AHMET WALK"
            textSize = 27f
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
                if (!isWalking) checkPermissionAndStart()
            }
        }

        val stopButton = Button(this).apply {
            text = "YÜRÜYÜŞÜ BİTİR"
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

                    stopService(
                        Intent(
                            this@MainActivity,
                            LocationTrackingService::class.java
                        )
                    )

                    statusText.text = "Yürüyüş durduruldu."
                }
            }
        }

        layout.addView(title)

        // Developer attribution card (portrait photo can be added later).
        val developerCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setBackgroundColor(Color.WHITE)
        }
        val initials = TextView(this).apply {
            text = "AD"
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(Color.rgb(25, 110, 65))
            }
        }
        developerCard.addView(initials, LinearLayout.LayoutParams(dp(52), dp(52)))
        val developerInfo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        developerInfo.addView(TextView(this).apply {
            text = "AHMET DALGIÇ"
            textSize = 16f
            setTextColor(Color.rgb(25, 110, 65))
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        developerInfo.addView(TextView(this).apply {
            text = "Ahmet Walk · Uygulama Geliştiricisi"
            textSize = 12f
            setTextColor(Color.DKGRAY)
        })
        developerCard.addView(developerInfo, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        layout.addView(developerCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10); bottomMargin = dp(10) })

        val attribution = TextView(this).apply {
            text = "Bu uygulama Ahmet Dalgıç tarafından geliştirilmiştir."
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.GRAY)
            setPadding(dp(4), dp(4), dp(4), dp(8))
        }
        layout.addView(attribution)
        layout.addView(statusText)

        layout.addView(
            mapView,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(280)
            )
        )

        layout.addView(makeLabel("MESAFE"))
        layout.addView(distanceText)
        layout.addView(makeLabel("SÜRE"))
        layout.addView(timeText)
        layout.addView(makeLabel("ORTALAMA HIZ"))
        layout.addView(speedText)
        layout.addView(startButton)
        layout.addView(stopButton)

        val emergencyButton = Button(this).apply {
            text = "ACİL DURUM — OĞLUNA ULAŞ"
            textSize = 16f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(190, 35, 35))
            setOnClickListener { showEmergencyDialog("Hüseyin acil yardım istiyor.") }
        }
        layout.addView(emergencyButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(58)
        ).apply { topMargin = dp(10); bottomMargin = dp(8) })

        layout.addView(TextView(this).apply {
            text = "HÜSEYİN İÇİN SESLİ SAĞLIK ASİSTANI\nYürüyüş sırasında otomatik sesli soru ve yanıt"
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(25, 110, 65))
            setPadding(dp(8), dp(8), dp(8), dp(8))
        })

        layout.addView(makeLabel("YÜRÜYÜŞ GEÇMİŞİ"))
        historyContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        layout.addView(historyContainer)
        refreshHistory()

        val scrollView = ScrollView(this)
        scrollView.addView(layout)
        setContentView(scrollView)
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
        for (i in history.length() - 1 downTo 0) {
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
            drawRoutePoints(points, false)
        } catch (_: Exception) {
        }
    }

    private fun showHistoryRoute(session: JSONObject) {
        try {
            val points = JSONArray(session.optString("route_points", "[]"))
            if (points.length() < 2) {
                statusText.text = "Bu eski yürüyüş için rota kaydı bulunmuyor."
                return
            }
            drawRoutePoints(points, true)
            statusText.text = "Seçtiğin yürüyüşün rotası haritada gösteriliyor."
        } catch (_: Exception) {
            statusText.text = "Bu yürüyüşün rotası açılamadı."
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
                val last = points.getJSONObject(points.length() - 1)
                mapLibreMap?.cameraPosition = CameraPosition.Builder()
                    .target(LatLng(last.getDouble("lat"), last.getDouble("lon")))
                    .zoom(15.0)
                    .build()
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
                        assistantHandler.postDelayed({ startListeningForAnswer() }, 1200)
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
            assistantQuestionIndex = 0
            assistantHandler.postDelayed({ askAssistantQuestion() }, 2500)
        } catch (e: Exception) {
            statusText.text = "Sesli asistan başlatılamadı: ${e.message}"
        }
    }

    private fun askAssistantQuestion() {
        if (!voiceAssistantActive || !isWalking) return
        val question = assistantQuestions[assistantQuestionIndex]
        assistantQuestionIndex = (assistantQuestionIndex + 1) % assistantQuestions.size
        statusText.text = "Asistan soruyor: $question"
        if (speechReady) {
            textToSpeech?.speak(question, TextToSpeech.QUEUE_FLUSH, null, "health-question")
        }
        val waitMs = (question.length * 65L + 1200L).coerceAtLeast(3500L)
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
        val normalized = answer.lowercase(Locale("tr", "TR"))
        statusText.text = if (answer.isBlank()) "Yanıt algılanamadı; tekrar dinlenecek." else "Hüseyin'in yanıtı alındı."
        val emergencyWords = listOf("kötü hissediyorum", "kendimi kötü", "başım dönüyor", "baş dönmesi",
            "bayıl", "fenalaştım", "çok halsiz", "titriyorum", "soğuk ter", "yardım edin", "yardım et")
        if (emergencyWords.any { normalized.contains(it) }) {
            stopVoiceAssistant()
            speak("Hüseyin, kendini kötü hissediyorsan yürüyüşü durdur. Acil iletişim ekranı açılıyor.")
            assistantHandler.postDelayed({ showEmergencyDialog("Hüseyin kendisini kötü hissettiğini söyledi.") }, 1800)
            return
        }
        assistantHandler.postDelayed({
            if (voiceAssistantActive && isWalking) askAssistantQuestion()
        }, 1800)
    }

    private fun stopVoiceAssistant() {
        voiceAssistantActive = false
        assistantHandler.removeCallbacksAndMessages(null)
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {}
        speechRecognizer = null
    }

    private fun showEmergencyDialog(reason: String) {
        val locationText = try {
            val points = JSONArray(getSharedPreferences("AhmetWalk", MODE_PRIVATE).getString("route_points", "[]"))
            if (points.length() > 0) {
                val last = points.getJSONObject(points.length() - 1)
                "https://maps.google.com/?q=${last.getDouble("lat")},${last.getDouble("lon")}"
            } else ""
        } catch (_: Exception) { "" }
        val message = buildString {
            append("Hüseyin kendisini iyi hissetmiyor. Lütfen hemen kendisiyle iletişime geçin. ")
            append(reason)
            if (locationText.isNotBlank()) append("\\nGüncel konum: $locationText")
            else append("\\nGüncel GPS konumu henüz alınamadı.")
        }
        AlertDialog.Builder(this)
            .setTitle("ACİL DURUM")
            .setMessage("$reason\\n\\nOğluna konumunu WhatsApp'tan gönderebilir veya telefonla arayabilirsin.")
            .setPositiveButton("WhatsApp'ta konum gönder") { _, _ ->
                val url = "https://wa.me/905425838582?text=${Uri.encode(message)}"
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                } catch (_: Exception) {
                    Toast.makeText(this, "WhatsApp açılamadı.", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("OĞLUNU ARA") { _, _ ->
                try {
                    startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$assistantPhone")))
                } catch (_: Exception) {
                    Toast.makeText(this, "Telefon uygulaması açılamadı.", Toast.LENGTH_LONG).show()
                }
            }
            .setNeutralButton("İptal", null)
            .show()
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
