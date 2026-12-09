
package com.ahmet.walk

import android.Manifest
import android.app.Activity
import android.app.Dialog
import android.location.Geocoder
import android.location.Location
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import kotlin.math.roundToInt
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.widget.*
import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Calendar
import java.util.Locale
import org.maplibre.android.MapLibre
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.Style
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.expressions.Expression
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
    private lateinit var routeStepsText: TextView
    private lateinit var queryDateButton: TextView
    private lateinit var queryStartButton: TextView
    private lateinit var queryEndButton: TextView
    private val queryCalendar = Calendar.getInstance()
    private var queryStartHour = 6
    private var queryStartMinute = 0
    private var queryEndHour = 17
    private var queryEndMinute = 0
    private var displayedRouteSessionDate: Long = -1L
    // Keep a selected historical/manual route visible instead of replacing it with live daily points.
    private var isSavedRouteSelected = false
    private var exactAlarmPromptShown = false

    private var mapLibreMap: MapLibreMap? = null
    private var routeSource: GeoJsonSource? = null
    private var routeStartSource: GeoJsonSource? = null
    private var routeEndSource: GeoJsonSource? = null
    private var routeArrowSource: GeoJsonSource? = null

    private val handler = Handler(Looper.getMainLooper())
    private var isWalking = false
    private var startTime = 0L
    private var manualStartTimeMillis = 0L
    private lateinit var manualStartButton: TextView
    private lateinit var manualStopButton: TextView
    private var textToSpeech: TextToSpeech? = null
    private var speechReady = false
    private var pendingSpeech: String? = null
    private var lastAnnouncedHundredMeters = 0
    private var speechRecognizer: SpeechRecognizer? = null
    private var voiceAssistantActive = false
    private var assistantQuestionIndex = 0
    private val assistantHandler = Handler(Looper.getMainLooper())
    private val assistantPhones = listOf(AppContacts.primaryNumber, "+905376414185")
    private val assistantQuestionQueue = mutableListOf<String>()
    private var assistantCurrentQuestion = ""
    private var sugarConfirmedForWalk = false
    private var threeHourCheckDone = false
    private var pendingCallFallback = false

    private val automaticMapUpdater = object : Runnable {
        override fun run() {
            if (::distanceText.isInitialized && ::timeText.isInitialized && ::speedText.isInitialized) {
                updateRouteLine()
                val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
                val distanceMeters = prefs.getFloat("distance_m", 0f)
                val elapsed = prefs.getLong("elapsed_seconds", 0L)
                val hours = elapsed / 3600L
                val minutes = (elapsed % 3600L) / 60L
                val seconds = elapsed % 60L
                distanceText.text = String.format(Locale("tr", "TR"), "%.2f km", distanceMeters / 1000f)
                timeText.text = String.format(Locale("tr", "TR"), "%02d:%02d:%02d", hours, minutes, seconds)
                speedText.text = String.format(Locale("tr", "TR"), "%.1f km/sa", prefs.getFloat("speed_kmh", 0f))
            }
            handler.postDelayed(this, 5000L)
        }
    }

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
                // Sesli asistan iptal edildi; mesafe ve adım bilgisi ekranda gösterilir.
            }

            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        MapLibre.getInstance(this)

        textToSpeech = TextToSpeech(this) { status ->
            val engine = textToSpeech
            val languageResult = if (status == TextToSpeech.SUCCESS && engine != null) {
                engine.setLanguage(Locale("tr", "TR"))
            } else {
                TextToSpeech.LANG_MISSING_DATA
            }
            speechReady = status == TextToSpeech.SUCCESS &&
                languageResult != TextToSpeech.LANG_MISSING_DATA &&
                languageResult != TextToSpeech.LANG_NOT_SUPPORTED
            if (speechReady) {
                pendingSpeech?.let {
                    engine?.speak(it, TextToSpeech.QUEUE_FLUSH, null, "ahmet-walk-pending")
                    pendingSpeech = null
                }
            } else {
                runOnUiThread {
                    if (::statusText.isInitialized) {
                        statusText.text = "Türkçe telefon konuşma sesi hazır değil. Ayarlardan Türkçe TTS sesini yükleyin."
                    }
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
                moveMapToCurrentLocation()
                updateRouteLine()
            }

            map.uiSettings.isZoomGesturesEnabled = true
            map.uiSettings.isScrollGesturesEnabled = true
            map.uiSettings.isRotateGesturesEnabled = false
            map.uiSettings.isTiltGesturesEnabled = false

            map.cameraPosition = CameraPosition.Builder()
                .zoom(14.5)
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
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.rgb(216, 232, 239))
            }
            elevation = dp(2).toFloat()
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
            text = "Çevrimdışı GPS rota takip sistemi"
            textSize = 12f
            setTextColor(Color.GRAY)
        })
        header.addView(titleBlock, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(TextView(this).apply {
            text = "🚶"
            textSize = 22f
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(Color.rgb(22, 105, 65))
            }
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        layout.addView(header)

        val emergencyCard = makeCard()
        emergencyCard.addView(TextView(this).apply {
            text = "🚨 ACİL YARDIM"
            textSize = 15f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.rgb(175, 35, 35))
            gravity = Gravity.CENTER
        })
        emergencyCard.gravity = Gravity.CENTER_HORIZONTAL
        val emergencyOuter = FrameLayout(this).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(Color.rgb(30, 55, 145))
            }
            contentDescription = "Acil yardım. İki saniye basılı tut."
        }
        val emergencyButton = TextView(this).apply {
            text = "🚨\nACİL DURUM\nBasılı Tutun\n(2 sn)"
            textSize = 15f
            gravity = Gravity.CENTER
            setLineSpacing(dp(2).toFloat(), 1f)
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(Color.rgb(220, 35, 48))
                setStroke(dp(4), Color.WHITE)
            }
        }
        emergencyOuter.addView(emergencyButton, FrameLayout.LayoutParams(
            dp(158), dp(158), Gravity.CENTER
        ))
        emergencyButton.text = "🚨\\nACİL DURUM"
        emergencyButton.contentDescription = "Acil durum. Dokununca yardım ekranı açılır."
        emergencyButton.setOnClickListener {
            emergencyButton.text = "🚨\\nYARDIM\\nİSTENİYOR"
            showEmergencyDialog("Hüseyin acil yardım istiyor.")
        }
        emergencyCard.addView(emergencyOuter, LinearLayout.LayoutParams(
            dp(174), dp(174)
        ).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(8)
            bottomMargin = dp(8)
        })
        emergencyCard.addView(TextView(this).apply {
            text = "📞 Arama için önce 1. numara; ulaşamazsan 2. numara. WhatsApp konumu yalnızca 1. numaraya gönderilir."
            textSize = 11f
            setTextColor(Color.GRAY)
            setPadding(0, dp(5), 0, 0)
        })
        emergencyCard.visibility = android.view.View.GONE
        layout.addView(emergencyCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(7) })



        statusText = TextView(this).apply {
            text = "Yürüyüşe hazır!"
            textSize = 13f
            setTextColor(Color.rgb(35, 90, 60))
            setPadding(dp(4), dp(10), dp(4), dp(8))
        }
        layout.addView(statusText)

        layout.addView(Button(this).apply {
            text = "🗺️ ÇEVRİMDIŞI HARİTA AYARLARI"
            isAllCaps = false
            setTypeface(null, android.graphics.Typeface.BOLD)
            setOnClickListener { startActivity(Intent(this@MainActivity, OfflineSetupActivity::class.java)) }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(54)).apply { bottomMargin = dp(8) })

        val mapCard = makeCard()
        mapCard.addView(TextView(this).apply {
            text = "CANLI ROTA  •  Haritayı tek parmakla kaydır"
            textSize = 12f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.rgb(70, 90, 78))
            setPadding(0, 0, 0, dp(7))
        })

        // Harita alanı: büyük dokunma hedefleri ve kolay yakınlaştırma.
        val mapFrame = FrameLayout(this)
        mapFrame.addView(mapView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(250)
        ))

        val mapControls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(5), dp(5), dp(5), dp(5))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.argb(225, 255, 255, 255))
                cornerRadius = dp(12).toFloat()
            }
        }

        fun addMapControl(label: String, description: String, action: () -> Unit) {
            val control = TextView(this).apply {
                text = label
                contentDescription = description
                textSize = 25f
                gravity = Gravity.CENTER
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(Color.rgb(25, 85, 58))
                setBackground(android.graphics.drawable.GradientDrawable().apply {
                    setColor(Color.WHITE)
                    cornerRadius = dp(9).toFloat()
                    setStroke(dp(1), Color.rgb(220, 230, 223))
                })
                setOnClickListener { action() }
            }
            mapControls.addView(control, LinearLayout.LayoutParams(dp(48), dp(48)).apply {
                bottomMargin = dp(5)
            })
        }

        addMapControl("+", "Haritayı büyüt", {
            mapLibreMap?.let { map ->
                map.animateCamera(CameraUpdateFactory.zoomTo(
                    (map.cameraPosition.zoom + 1.0).coerceAtMost(20.0)
                ))
            }
        })
        addMapControl("−", "Haritayı küçült", {
            mapLibreMap?.let { map ->
                map.animateCamera(CameraUpdateFactory.zoomTo(
                    (map.cameraPosition.zoom - 1.0).coerceAtLeast(3.0)
                ))
            }
        })
        addMapControl("◎", "Konumuma dön", {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
                checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                statusText.text = "Konum izni verilirse bulunduğun yere dönebilirim."
            } else {
                val saved = latestOfflineGpsPoint()
                if (saved != null) {
                    mapLibreMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(saved, 16.0))
                } else {
                    statusText.text = "Henüz GPS noktası yok. GPS'i açıp açık alanda birkaç saniye bekle."
                }
            }
        })

        mapFrame.addView(mapControls, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.END or Gravity.TOP
        ).apply {
            topMargin = dp(10)
            marginEnd = dp(10)
        })

        // Haritaya dokununca veya tam ekran simgesine basınca haritayı tam ekran aç.
        fun openFullscreenMap() {
            if (mapView.parent !== mapFrame) return
            val dialog = Dialog(this)
            val fullscreenFrame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
            val closeButton = TextView(this).apply {
                text = "✕  KAPAT"
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setPadding(dp(14), dp(10), dp(14), dp(10))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(Color.argb(220, 25, 45, 35))
                    cornerRadius = dp(12).toFloat()
                }
                setOnClickListener { dialog.dismiss() }
            }
            (mapView.parent as? ViewGroup)?.removeView(mapView)
            (mapControls.parent as? ViewGroup)?.removeView(mapControls)
            fullscreenFrame.addView(mapView, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            ))
            fullscreenFrame.addView(mapControls, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.END or Gravity.TOP
            ).apply { topMargin = dp(64); marginEnd = dp(12) })
            fullscreenFrame.addView(closeButton, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(48), Gravity.START or Gravity.TOP
            ).apply { topMargin = dp(12); marginStart = dp(12) })
            dialog.setContentView(fullscreenFrame)
            dialog.setOnDismissListener {
                (mapView.parent as? ViewGroup)?.removeView(mapView)
                (mapControls.parent as? ViewGroup)?.removeView(mapControls)
                mapFrame.addView(mapView, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(250)
                ))
                mapFrame.addView(mapControls, FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.END or Gravity.TOP
                ).apply { topMargin = dp(10); marginEnd = dp(10) })
            }
            dialog.show()
            dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.BLACK))
            dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            dialog.window?.setFlags(
                android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN,
                android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN
            )
        }
        mapView.setOnClickListener { openFullscreenMap() }
        val expandMapButton = TextView(this).apply {
            text = "⛶"
            contentDescription = "Haritayı tam ekran aç"
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.argb(220, 25, 45, 35))
                cornerRadius = dp(10).toFloat()
            }
            setOnClickListener { openFullscreenMap() }
        }
        mapFrame.addView(expandMapButton, FrameLayout.LayoutParams(
            dp(48), dp(48), Gravity.START or Gravity.TOP
        ).apply { topMargin = dp(10); marginStart = dp(10) })
        mapCard.addView(mapFrame, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(250)
        ))
        mapCard.addView(TextView(this).apply {
            text = "GEÇİLEN SOKAKLAR VE CADDELER"
            textSize = 12f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.rgb(70, 90, 78))
            setPadding(0, dp(12), 0, dp(5))
        })
        routeStepsText = TextView(this).apply {
            text = "GPS koordinatları internet olmadan kaydedilir. Harita görüntüsü ve sokak adları için çevrimdışı harita verisi gerekir."
            textSize = 13f
            setTextColor(Color.rgb(55, 65, 58))
            setPadding(dp(10), dp(9), dp(10), dp(9))
            setBackgroundColor(Color.rgb(246, 249, 247))
        }
        mapCard.addView(routeStepsText, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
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

        val automaticTrackingCard = makeCard()
        automaticTrackingCard.addView(TextView(this).apply {
            text = "OTOMATİK GPS KAYDI"
            textSize = 13f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.rgb(22, 105, 65))
        })
        automaticTrackingCard.addView(TextView(this).apply {
            text = "Her gün 06.00–17.00 arasında GPS rotan otomatik kaydedilir. Kayıtlar telefonda çevrimdışı saklanır."
            textSize = 12f
            setTextColor(Color.DKGRAY)
            setPadding(0, dp(5), 0, 0)
        })
        layout.addView(automaticTrackingCard)

        val manualWalkCard = makeCard()
        manualWalkCard.addView(TextView(this).apply {
            text = "MANUEL YÜRÜYÜŞ KAYDI"
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.rgb(22, 105, 65))
        })
        manualWalkCard.addView(TextView(this).apply {
            text = "İstediğin zaman başlatıp bitir. Bu kayıt, gün boyu otomatik GPS geçmişinden ayrı saklanır."
            textSize = 12f
            setTextColor(Color.DKGRAY)
            setPadding(0, dp(5), 0, dp(8))
        })
        manualStartButton = TextView(this).apply {
            text = "▶ YÜRÜYÜŞÜ\nBAŞLAT"
            textSize = 14f
            includeFontPadding = false
            maxLines = 2
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1f)
            setPadding(dp(4), dp(3), dp(4), dp(3))
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(18, 180, 130))
                cornerRadius = dp(16).toFloat()
            }
            isClickable = true
            isFocusable = true
            setOnClickListener { beginManualWalk() }
        }
        manualStopButton = TextView(this).apply {
            text = "■  YÜRÜYÜŞÜ BİTİR\nYürüyüşü Sonlandır"
            textSize = 16f
            gravity = Gravity.CENTER
            setLineSpacing(dp(2).toFloat(), 1f)
            setPadding(dp(6), dp(8), dp(6), dp(8))
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(113, 55, 232))
                cornerRadius = dp(16).toFloat()
            }
            isClickable = true
            isFocusable = true
            setOnClickListener { stopManualWalk() }
        }
        val manualButtonRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        manualButtonRow.addView(manualStartButton, LinearLayout.LayoutParams(
            0, dp(100), 1f
        ).apply { marginEnd = dp(8) })
        manualButtonRow.addView(manualStopButton, LinearLayout.LayoutParams(
            0, dp(100), 1f
        ).apply { marginStart = dp(8) })
        manualWalkCard.addView(manualButtonRow)
        layout.addView(manualWalkCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })
        updateManualWalkButtons()

        val healthCard = makeCard()
        healthCard.addView(TextView(this).apply {
            text = "🎙 HÜSEYİN İÇİN SESLİ ASİSTAN"
            textSize = 13f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.rgb(22, 105, 65))
        })
        healthCard.addView(TextView(this).apply {
            text = "Yürüyüş öncesi şeker kontrolü ve üç saat sonra sağlık kontrolü."
            textSize = 11f
            setTextColor(Color.DKGRAY)
            setPadding(0, dp(5), 0, 0)
        })
        healthCard.visibility = android.view.View.GONE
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
            text = "🎙  SESLİ KAN ŞEKERİ VE İNSÜLİN GİRİŞİ"
            textSize = 17f
            isAllCaps = false
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(0, 139, 145))
                cornerRadius = dp(16).toFloat()
            }
            minHeight = dp(76)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setOnClickListener {
                startActivity(Intent(this@MainActivity, VoiceDiabetesEntryActivity::class.java))
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(78)))
        diabetesCard.addView(Button(this).apply {
            text = "Diyabet Geçmişi ve Raporlar"
            isAllCaps = false
            setOnClickListener {
                startActivity(Intent(this@MainActivity, DiabetesTrackerActivity::class.java))
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50)).apply { topMargin = dp(6) })
        diabetesCard.visibility = android.view.View.GONE
        layout.addView(diabetesCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })

        val reportCard = makeCard()
        reportCard.addView(TextView(this).apply {
            text = "📤 GÜNLÜK RAPOR VE ARŞİV"
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.rgb(22, 105, 65))
        })
        reportCard.addView(TextView(this).apply {
            text = "Yürüyüş ve diyabet raporunu PDF, tüm geçmiş kayıtlarını yedek dosyası olarak WhatsApp’tan 1. sıradaki Ahmet numarasına gönder."
            textSize = 12f
            setTextColor(Color.DKGRAY)
            setPadding(0, dp(5), 0, dp(7))
        })
        reportCard.addView(Button(this).apply {
            text = "📄 Günlük rapor ve arşivi gönder"
            isAllCaps = false
            setOnClickListener { startActivity(Intent(this@MainActivity, DailyReportActivity::class.java)) }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)))
        reportCard.visibility = android.view.View.GONE
        layout.addView(reportCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })

        val queryCard = makeCard()
        queryCard.addView(TextView(this).apply {
            text = "Kayıtlı Güzergâh"
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.rgb(22, 105, 65))
            setPadding(0, 0, 0, dp(10))
        })
        queryDateButton = TextView(this).apply {
            text = SimpleDateFormat("dd.MM.yyyy", Locale("tr", "TR")).format(Date(queryCalendar.timeInMillis))
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(35, 75, 55))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(246, 249, 247))
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), Color.rgb(220, 230, 223))
            }
            setOnClickListener {
                DatePickerDialog(this@MainActivity, { _, year, month, day ->
                    queryCalendar.set(year, month, day)
                    queryDateButton.text = SimpleDateFormat("dd.MM.yyyy", Locale("tr", "TR")).format(Date(queryCalendar.timeInMillis))
                }, queryCalendar.get(Calendar.YEAR), queryCalendar.get(Calendar.MONTH), queryCalendar.get(Calendar.DAY_OF_MONTH)).show()
            }
        }
        queryCard.addView(TextView(this).apply {
            text = "Tarih"
            textSize = 11f
            setTextColor(Color.GRAY)
        })
        queryCard.addView(queryDateButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)).apply { bottomMargin = dp(8) })

        val queryTimes = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun updateQueryTimeButtons() {
            queryStartButton.text = String.format(Locale("tr", "TR"), "%02d:%02d", queryStartHour, queryStartMinute)
            queryEndButton.text = String.format(Locale("tr", "TR"), "%02d:%02d", queryEndHour, queryEndMinute)
        }
        queryStartButton = TextView(this).apply {
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(35, 75, 55))
            setPadding(dp(8), dp(10), dp(8), dp(10))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(246, 249, 247))
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), Color.rgb(220, 230, 223))
            }
            setOnClickListener {
                TimePickerDialog(this@MainActivity, { _, hour, minute ->
                    queryStartHour = hour
                    queryStartMinute = minute
                    updateQueryTimeButtons()
                }, queryStartHour, queryStartMinute, true).show()
            }
        }
        queryEndButton = TextView(this).apply {
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(35, 75, 55))
            setPadding(dp(8), dp(10), dp(8), dp(10))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(246, 249, 247))
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), Color.rgb(220, 230, 223))
            }
            setOnClickListener {
                TimePickerDialog(this@MainActivity, { _, hour, minute ->
                    queryEndHour = hour
                    queryEndMinute = minute
                    updateQueryTimeButtons()
                }, queryEndHour, queryEndMinute, true).show()
            }
        }
        val startColumn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        startColumn.addView(TextView(this).apply { text = "Başlangıç saati"; textSize = 11f; setTextColor(Color.GRAY) })
        startColumn.addView(queryStartButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)))
        val endColumn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        endColumn.addView(TextView(this).apply { text = "Bitiş saati"; textSize = 11f; setTextColor(Color.GRAY) })
        endColumn.addView(queryEndButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)))
        queryTimes.addView(startColumn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(5) })
        queryTimes.addView(endColumn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(5) })
        queryCard.addView(queryTimes)
        updateQueryTimeButtons()
        queryCard.addView(Button(this).apply {
            text = "SEÇİLEN GÜZERGÂHI GÖSTER"
            isAllCaps = false
            textSize = 14f
            setTextColor(Color.WHITE)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(24, 122, 72))
                cornerRadius = dp(10).toFloat()
            }
            setOnClickListener { showRouteForSelectedRange() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50)).apply { topMargin = dp(12) })
        layout.addView(queryCard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })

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
        historyCard.addView(Button(this).apply {
            text = "✉ GMAIL İLE ROTAYI GÖNDER"
            isAllCaps = false
            textSize = 15f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.rgb(22, 105, 65))
                cornerRadius = dp(14).toFloat()
            }
            setOnClickListener { exportSelectedDayToGmail() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(54)).apply { topMargin = dp(12) })
        layout.addView(historyCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })
        refreshHistory()

        val scrollView = ScrollView(this)
        scrollView.addView(layout)
        setContentView(scrollView)
        handler.removeCallbacks(automaticMapUpdater)
        handler.post(automaticMapUpdater)
        DiabetesReminderScheduler.scheduleDaily(this)
        AutoWalkScheduler.schedule(this)
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 103)
        } else {
            guideAutomaticTrackingPermissions()
            ensureAutomaticTracking()
        }
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 102)
        }
    }


    private fun guideAutomaticTrackingPermissions() {
        if (android.os.Build.VERSION.SDK_INT >= 29 &&
            checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            AlertDialog.Builder(this)
                .setTitle("Arka planda konum izni")
                .setMessage("Otomatik GPS kaydı için Uygulama bilgisi > İzinler > Konum bölümünden 'Her zaman izin ver' seçilmelidir. İnternet gerekmez; GPS açık olmalıdır.")
                .setPositiveButton("Uygulama ayarlarını aç") { _, _ ->
                    try {
                        startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                    } catch (_: Exception) { }
                }
                .setNegativeButton("Daha sonra", null)
                .show()
            return
        }
        if (android.os.Build.VERSION.SDK_INT >= 31 && !exactAlarmPromptShown) {
            val alarm = getSystemService(ALARM_SERVICE) as android.app.AlarmManager
            if (!alarm.canScheduleExactAlarms()) {
                exactAlarmPromptShown = true
                AlertDialog.Builder(this)
                    .setTitle("Otomatik saat ayarı")
                    .setMessage("06.00 ve 17.00 saatlerine daha yakın çalışması için Ahmet Walk uygulamasına 'Alarmlar ve hatırlatıcılar' izni ver. İzin verilmezse Android daha geç çalıştırabilir.")
                    .setPositiveButton("Ayarları aç") { _, _ ->
                        try {
                            startActivity(Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
                        } catch (_: Exception) { }
                    }
                    .setNegativeButton("Şimdilik geç", null)
                    .show()
            }
        }
    }

    private fun ensureAutomaticTracking() {
        val fineGranted = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val backgroundGranted = android.os.Build.VERSION.SDK_INT < 29 ||
            checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fineGranted || !backgroundGranted) return

        val now = Calendar.getInstance()
        val hour = now.get(Calendar.HOUR_OF_DAY)
        val minute = now.get(Calendar.MINUTE)
        val inTrackingWindow = (hour > 6 || (hour == 6 && minute >= 0)) &&
            hour < 17
        val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
        if (inTrackingWindow && !prefs.getBoolean("walk_service_active", false)) {
            try {
                // Mark the launch immediately so onResume cannot start a duplicate service.
                prefs.edit().putBoolean("auto_walk_active", true).putBoolean("walk_service_active", true).apply()
                val serviceIntent = Intent(this, LocationTrackingService::class.java).putExtra("auto_tracking", true)
                if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(serviceIntent) else startService(serviceIntent)
                statusText.text = "Otomatik GPS kaydı aktif. 17.00'de kendiliğinden duracak."
            } catch (e: Exception) {
                prefs.edit().putBoolean("walk_service_active", false).apply()
                statusText.text = "GPS otomatik başlatılamadı: ${e.message}"
            }
        } else if (prefs.getBoolean("walk_service_active", false)) {
            statusText.text = "GPS arka planda otomatik kayıt yapıyor."
        } else {
            statusText.text = "Otomatik kayıt her gün 06.00–17.00 arasında çalışır."
        }
    }

    private fun showRouteForSelectedRange() {
        val start = Calendar.getInstance().apply {
            timeInMillis = queryCalendar.timeInMillis
            set(Calendar.HOUR_OF_DAY, queryStartHour)
            set(Calendar.MINUTE, queryStartMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val end = Calendar.getInstance().apply {
            timeInMillis = queryCalendar.timeInMillis
            set(Calendar.HOUR_OF_DAY, queryEndHour)
            set(Calendar.MINUTE, queryEndMinute)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }
        val startMinuteOfDay = queryStartHour * 60 + queryStartMinute
        val endMinuteOfDay = queryEndHour * 60 + queryEndMinute
        if (startMinuteOfDay < 6 * 60 || endMinuteOfDay > 17 * 60) {
            statusText.text = "Rota sorgusu 06.00–17.00 kayıt saatleri içinde olmalı."
            return
        }
        if (end.timeInMillis <= start.timeInMillis) {
            statusText.text = "Bitiş saati başlangıç saatinden sonra olmalı."
            return
        }

        val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
        val selectedDay = Calendar.getInstance().apply {
            timeInMillis = queryCalendar.timeInMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val isToday = selectedDay.timeInMillis == today.timeInMillis
        // Bir günde kaydedilmiş otomatik ve manuel rotaları birlikte sorgula.
        val history = try { JSONArray(prefs.getString("walk_history", "[]")) } catch (_: Exception) { JSONArray() }
        val mergedPoints = mutableListOf<JSONObject>()
        if (isToday && prefs.getBoolean("walk_service_active", false)) {
            val livePoints = try { JSONArray(prefs.getString("route_points", "[]")) } catch (_: Exception) { JSONArray() }
            for (i in 0 until livePoints.length()) livePoints.optJSONObject(i)?.let { mergedPoints.add(it) }
        }
        for (i in 0 until history.length()) {
            val session = history.optJSONObject(i) ?: continue
            val sessionDay = Calendar.getInstance().apply {
                timeInMillis = session.optLong("date")
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            if (sessionDay.timeInMillis != selectedDay.timeInMillis) continue
            val sessionPoints = try { JSONArray(session.optString("route_points", "[]")) } catch (_: Exception) { JSONArray() }
            for (j in 0 until sessionPoints.length()) sessionPoints.optJSONObject(j)?.let { mergedPoints.add(it) }
        }
        val allPoints = JSONArray()
        mergedPoints
            .distinctBy { "${it.optLong("time")}-${it.optDouble("lat")}-${it.optDouble("lon")}" }
            .sortedBy { it.optLong("time") }
            .forEach { allPoints.put(it) }

        val filtered = JSONArray()
        for (i in 0 until allPoints.length()) {
            val point = allPoints.optJSONObject(i) ?: continue
            val timestamp = point.optLong("time", 0L)
            if (timestamp in start.timeInMillis..end.timeInMillis) filtered.put(point)
        }
        if (filtered.length() < 2) {
            isSavedRouteSelected = false
            statusText.text = "Seçilen saat aralığında yeterli GPS kaydı bulunamadı. 06.00–17.00 arasındaki kayıtları ve seçtiğin tarihi kontrol et."
            routeStepsText.text = "Bu tarih ve saat aralığında haritada çizilebilecek en az iki GPS noktası bulunamadı."
            return
        }

        var distanceMeters = 0f
        var previous: JSONObject? = null
        for (i in 0 until filtered.length()) {
            val point = filtered.getJSONObject(i)
            if (previous != null) {
                val result = FloatArray(1)
                Location.distanceBetween(previous.getDouble("lat"), previous.getDouble("lon"),
                    point.getDouble("lat"), point.getDouble("lon"), result)
                distanceMeters += result[0]
            }
            previous = point
        }
        isSavedRouteSelected = true
        drawRoutePoints(filtered, true)
        displayedRouteSessionDate = selectedDay.timeInMillis
        val dateLabel = SimpleDateFormat("dd.MM.yyyy", Locale("tr", "TR")).format(Date(selectedDay.timeInMillis))
        val timeLabel = String.format(Locale("tr", "TR"), "%02d:%02d–%02d:%02d",
            queryStartHour, queryStartMinute, queryEndHour, queryEndMinute)
        val firstTimestamp = filtered.optJSONObject(0)?.optLong("time") ?: 0L
        val lastTimestamp = filtered.optJSONObject(filtered.length() - 1)?.optLong("time") ?: firstTimestamp
        val durationSeconds = ((lastTimestamp - firstTimestamp) / 1000L).coerceAtLeast(0L)
        val averageSpeed = if (durationSeconds > 0L) (distanceMeters / 1000.0) / (durationSeconds / 3600.0) else 0.0
        routeStepsText.text = "SEÇİLEN GÜZERGÂH\nTarih: $dateLabel\nSaat: $timeLabel\nGPS noktası: ${filtered.length()}\nToplam mesafe: %.2f km\nSüre: %02d:%02d:%02d\nOrtalama hız: %.1f km/sa\n\nGeçilen sokaklar yükleniyor…".format(
            Locale("tr", "TR"), distanceMeters / 1000f, durationSeconds / 3600L,
            (durationSeconds % 3600L) / 60L, durationSeconds % 60L, averageSpeed
        )
        resolveSelectedStreetNames(filtered, selectedDay.timeInMillis)
        statusText.text = "Seçtiğin saat aralığının GPS rotası gösteriliyor."
    }

    private fun resolveSelectedStreetNames(points: JSONArray, selectedDate: Long) {
        Thread {
            val names = mutableListOf<String>()
            try {
                val geocoder = Geocoder(this, Locale("tr", "TR"))
                val sampled = mutableListOf<JSONObject>()
                var last: JSONObject? = null
                var distanceSince = 0f
                for (i in 0 until points.length()) {
                    val point = points.optJSONObject(i) ?: continue
                    if (last == null) {
                        sampled.add(point)
                        last = point
                        continue
                    }
                    val delta = FloatArray(1)
                    Location.distanceBetween(
                        last!!.optDouble("lat"), last!!.optDouble("lon"),
                        point.optDouble("lat"), point.optDouble("lon"), delta
                    )
                    distanceSince += delta[0]
                    if (distanceSince >= 80f) {
                        sampled.add(point)
                        last = point
                        distanceSince = 0f
                    }
                }
                points.optJSONObject(points.length() - 1)?.let { if (sampled.lastOrNull() !== it) sampled.add(it) }
                val selected = if (sampled.size <= 30) sampled else {
                    val stride = (sampled.size - 1).toDouble() / 29.0
                    (0 until 30).map { sampled[(it * stride).toInt()] }
                }
                for (point in selected) {
                    try {
                        val address = geocoder.getFromLocation(point.optDouble("lat"), point.optDouble("lon"), 1)?.firstOrNull()
                        val road = address?.thoroughfare?.takeIf { it.isNotBlank() }
                            ?: address?.featureName?.takeIf { it.isNotBlank() }
                        val area = listOfNotNull(
                            address?.subLocality?.takeIf { it.isNotBlank() },
                            address?.subAdminArea?.takeIf { it.isNotBlank() },
                            address?.adminArea?.takeIf { it.isNotBlank() },
                            address?.countryName?.takeIf { it.isNotBlank() }
                        ).distinct().joinToString(" / ")
                        val entry = when {
                            road != null && area.isNotBlank() -> "$road — $area"
                            road != null -> road
                            area.isNotBlank() -> "Sokak adı alınamadı — $area"
                            else -> null
                        }
                        if (entry != null && names.lastOrNull() != entry) names.add(entry)
                    } catch (_: Exception) { }
                }
            } catch (_: Exception) { }
            runOnUiThread {
                if (displayedRouteSessionDate != selectedDate || !isSavedRouteSelected) return@runOnUiThread
                val old = routeStepsText.text.toString().substringBefore("\n\nGEÇİLEN SOKAKLAR")
                val streetList = if (names.isEmpty()) {
                    "Sokak adları bu cihazda harita servisinden alınamadı."
                } else {
                    names.mapIndexed { index, name -> "${index + 1}. $name" }.joinToString("\n")
                }
                routeStepsText.text = "$old\n\nGEÇİLEN SOKAKLAR\n$streetList"
            }
        }.start()
    }

    private fun saveWalkingSession(distanceKm: Float, durationSeconds: Long, averageSpeed: Float): Long {
        val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
        val sessionDate = System.currentTimeMillis()
        val history = try {
            JSONArray(prefs.getString("walk_history", "[]"))
        } catch (_: Exception) {
            JSONArray()
        }

        val session = JSONObject().apply {
            put("date", sessionDate)
            put("distance_km", distanceKm.toDouble())
            put("duration_seconds", durationSeconds)
            put("average_speed", averageSpeed.toDouble())
            // Save a separate copy of this walk's GPS route in its history entry.
            put("route_points", prefs.getString("route_points", "[]"))
        }
        history.put(session)

        // Geçmişteki hiçbir yürüyüşü otomatik olarak silme.
        prefs.edit().putString("walk_history", history.toString()).commit()
        return sessionDate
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
        // Tüm geçmiş kayıtları göster; en yeni yürüyüş en üstte.
        for (i in history.length() - 1 downTo 0) {
            val session = history.optJSONObject(i) ?: continue
            val date = dateFormat.format(Date(session.optLong("date")))
            val distance = session.optDouble("distance_km", 0.0)
            val duration = session.optLong("duration_seconds", 0L)
            val hours = duration / 3600
            val minutes = (duration % 3600) / 60
            val seconds = duration % 60
            val speed = session.optDouble("average_speed", 0.0)

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(8), dp(10), dp(8))
                setBackgroundColor(Color.WHITE)
            }
            val item = TextView(this).apply {
                text = "$date\nMesafe: %.2f km   Süre: %02d:%02d:%02d   Hız: %.1f km/sa".format(
                    Locale("tr", "TR"), distance, hours, minutes, seconds, speed
                ) + "\\nHaritada görmek için dokun"
                textSize = 13f
                setTextColor(Color.rgb(45, 65, 50))
                setPadding(dp(4), dp(8), dp(4), dp(8))
                isClickable = true
                setOnClickListener { showHistoryRoute(session) }
            }
            row.addView(item, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val emailButton = TextView(this).apply {
                text = "Gmail\\nGönder"
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setPadding(dp(10), dp(10), dp(10), dp(10))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(Color.rgb(190, 55, 65))
                    cornerRadius = dp(10).toFloat()
                }
                setOnClickListener { shareHistorySessionToGmail(session) }
            }
            row.addView(emailButton, LinearLayout.LayoutParams(dp(76), ViewGroup.LayoutParams.WRAP_CONTENT))
            val params = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            params.bottomMargin = dp(8)
            historyContainer.addView(row, params)
        }
    }

    private fun shareHistorySessionToGmail(session: JSONObject) {
        try {
            val points = try { JSONArray(session.optString("route_points", "[]")) } catch (_: Exception) { JSONArray() }
            if (points.length() < 2) {
                Toast.makeText(this, "Bu yürüyüşte Gmail'e gönderilecek yeterli GPS noktası yok.", Toast.LENGTH_LONG).show()
                return
            }
            val dateMillis = session.optLong("date", session.optLong("start_time", System.currentTimeMillis()))
            val dateText = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.US).format(Date(dateMillis))
            val trackName = if (session.optBoolean("manual", false)) "Manuel yürüyüş" else "GPS yürüyüşü"
            val track = StringBuilder()
            for (i in 0 until points.length()) {
                val point = points.optJSONObject(i) ?: continue
                val lat = point.optDouble("lat", Double.NaN)
                val lon = point.optDouble("lon", Double.NaN)
                if (!lat.isFinite() || !lon.isFinite()) continue
                track.append("<trkpt lat=\\"").append(lat).append("\\" lon=\\"").append(lon).append("\\">")
                val stamp = point.optLong("time", 0L)
                if (stamp > 0L) {
                    val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
                    formatter.timeZone = java.util.TimeZone.getTimeZone("UTC")
                    track.append("<time>").append(formatter.format(Date(stamp))).append("</time>")
                }
                track.append("</trkpt>")
            }
            if (track.isEmpty()) {
                Toast.makeText(this, "Geçerli GPS koordinatı bulunamadı.", Toast.LENGTH_LONG).show()
                return
            }
            val gpx = "<?xml version=\\"1.0\\" encoding=\\"UTF-8\\"?><gpx version=\\"1.1\\" creator=\\"Ahmet Walk\\" xmlns=\\"http://www.topografix.com/GPX/1/1\\"><trk><name>$trackName - $dateText</name><trkseg>$track</trkseg></trk></gpx>"
            val folder = File(cacheDir, "shared_reports").apply { mkdirs() }
            val file = File(folder, "ahmet-walk-$dateText.gpx")
            file.writeText(gpx, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val distance = session.optDouble("distance_km", 0.0)
            val duration = session.optLong("duration_seconds", 0L)
            val dateLabel = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("tr", "TR")).format(Date(dateMillis))
            val body = "Ahmet Walk yürüyüş kaydı\\nTarih: $dateLabel\\nMesafe: %.2f km\\nSüre: %02d:%02d:%02d\\n\\nGPS rota dosyası ektedir.".format(Locale("tr", "TR"), distance, duration / 3600, (duration % 3600) / 60, duration % 60)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/gpx+xml"
                putExtra(Intent.EXTRA_EMAIL, arrayOf("dalgic.ahmt.35@gmail.com"))
                putExtra(Intent.EXTRA_SUBJECT, "Ahmet Walk rota kaydı - $dateText")
                putExtra(Intent.EXTRA_TEXT, body)
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, "Yürüyüş kaydını Gmail ile gönder"))
        } catch (e: Exception) {
            Toast.makeText(this, "Gmail paylaşımı açılamadı: ${e.message}", Toast.LENGTH_LONG).show()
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

        // Başlangıç ve bitiş işaretleri için ayrı nokta kaynakları.
        val startSource = GeoJsonSource("route-start-source", emptyGeoJson)
        val endSource = GeoJsonSource("route-end-source", emptyGeoJson)
        val arrowSource = GeoJsonSource("route-arrow-source", emptyGeoJson)
        style.addSource(startSource)
        style.addSource(endSource)
        style.addSource(arrowSource)
        routeStartSource = startSource
        routeEndSource = endSource
        routeArrowSource = arrowSource

        val lineLayer = LineLayer(
            "route-line",
            "route-source"
        ).withProperties(
            PropertyFactory.lineColor(Color.rgb(35, 115, 235)),
            PropertyFactory.lineWidth(6f)
        )
        style.addLayer(lineLayer)

        val startLayer = CircleLayer("route-start-marker", "route-start-source")
            .withProperties(
                PropertyFactory.circleRadius(9f),
                PropertyFactory.circleColor(Color.rgb(25, 170, 75)),
                PropertyFactory.circleStrokeColor(Color.WHITE),
                PropertyFactory.circleStrokeWidth(3f)
            )
        style.addLayer(startLayer)

        val endLayer = CircleLayer("route-end-marker", "route-end-source")
            .withProperties(
                PropertyFactory.circleRadius(9f),
                PropertyFactory.circleColor(Color.rgb(220, 45, 45)),
                PropertyFactory.circleStrokeColor(Color.WHITE),
                PropertyFactory.circleStrokeWidth(3f)
            )
        style.addLayer(endLayer)

        val arrowLayer = SymbolLayer("route-direction-arrows", "route-arrow-source")
            .withProperties(
                PropertyFactory.textField("➤"),
                PropertyFactory.textColor(Color.rgb(145, 45, 210)),
                PropertyFactory.textHaloColor(Color.WHITE),
                PropertyFactory.textHaloWidth(1.5f),
                PropertyFactory.textSize(20f),
                PropertyFactory.textRotate(Expression.get("bearing")),
                PropertyFactory.textRotationAlignment("map"),
                PropertyFactory.textAllowOverlap(true),
                PropertyFactory.textIgnorePlacement(true)
            )
        style.addLayer(arrowLayer)
    }

    private fun updateRouteLine() {
        if (isSavedRouteSelected) return
        val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
        if (!isWalking && prefs.getBoolean("hide_live_route", false)) return
        try {
            val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
            // Manuel yürüyüş sürerken o yürüyüşün noktalarını canlı çiz.
            val key = if (isWalking) "manual_route_points" else "route_points"
            val points = JSONArray(prefs.getString(key, "[]"))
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
                isSavedRouteSelected = true
                drawRoutePoints(points, true)
                displayedRouteSessionDate = latest.optLong("date", -1L)
                showSavedStreetSummary(latest)
                val savedSummary = latest.optString("route_streets", "")
                if (savedSummary.isBlank() || savedSummary.contains("internet bağlantısıyla", ignoreCase = true)) {
                    analyzeStreetRoute(latest.optLong("date", -1L), points)
                }
            }
        } catch (_: Exception) {}
    }

    private fun showHistoryRoute(session: JSONObject) {
        try {
            val points = JSONArray(session.optString("route_points", "[]"))
            if (points.length() < 2) {
                statusText.text = "Bu yürüyüşün kaydı var ancak haritada çizilecek en az iki GPS noktası bulunmuyor."
                return
            }
            isSavedRouteSelected = true
            drawRoutePoints(points, true)
            displayedRouteSessionDate = session.optLong("date", -1L)
            showSavedStreetSummary(session)
            val savedSummary = session.optString("route_streets", "")
            if (savedSummary.isBlank() || savedSummary.contains("internet bağlantısıyla", ignoreCase = true)) {
                analyzeStreetRoute(session.optLong("date", -1L), points)
            }
            statusText.text = "Seçtiğin yürüyüşün rotası haritada gösteriliyor."
        } catch (_: Exception) {
            statusText.text = "Bu yürüyüşün rotası açılamadı."
        }
    }

    private fun showSavedStreetSummary(session: JSONObject) {
        if (!::routeStepsText.isInitialized) return
        val summary = session.optString("route_streets", "")
        routeStepsText.text = if (summary.isNotBlank()) summary
            else "Bu yürüyüş için sokak adları henüz çıkarılmamış. Rota seçildiğinde çözümleme yapılacak."
    }

    private fun analyzeStreetRoute(sessionDate: Long, points: JSONArray) {
        if (points.length() < 2) {
            val message = "Sokak listesi oluşturmak için yeterli GPS noktası kaydedilmedi."
            saveStreetSummary(sessionDate, message)
            if (displayedRouteSessionDate == sessionDate && ::routeStepsText.isInitialized) routeStepsText.text = message
            return
        }

        Thread {
            val streetNames = mutableListOf<String>()
            try {
                val geocoder = Geocoder(this, Locale("tr", "TR"))
                val sampled = mutableListOf<JSONObject>()
                var lastSample: JSONObject? = null
                var distanceSinceSample = 0f
                for (i in 0 until points.length()) {
                    val point = points.optJSONObject(i) ?: continue
                    if (lastSample == null) {
                        sampled.add(point)
                        lastSample = point
                        continue
                    }
                    val from = FloatArray(1)
                    Location.distanceBetween(
                        lastSample!!.getDouble("lat"), lastSample!!.getDouble("lon"),
                        point.getDouble("lat"), point.getDouble("lon"), from
                    )
                    distanceSinceSample += from[0]
                    if (distanceSinceSample >= 80f) {
                        sampled.add(point)
                        lastSample = point
                        distanceSinceSample = 0f
                    }
                }
                val finalPoint = points.optJSONObject(points.length() - 1)
                if (finalPoint != null && (sampled.isEmpty() || sampled.last() !== finalPoint)) sampled.add(finalPoint)

                val maxSamples = 35
                val selected = if (sampled.size <= maxSamples) sampled else {
                    val stride = (sampled.size - 1).toDouble() / (maxSamples - 1).toDouble()
                    (0 until maxSamples).map { sampled[(it * stride).toInt()] }
                }

                for (point in selected) {
                    try {
                        val addresses = geocoder.getFromLocation(
                            point.getDouble("lat"), point.getDouble("lon"), 1
                        )
                        val address = addresses?.firstOrNull()
                        val road = address?.thoroughfare?.takeIf { it.isNotBlank() }
                            ?: address?.featureName?.takeIf { it.isNotBlank() }
                        val neighborhood = address?.subLocality?.takeIf { it.isNotBlank() }
                            ?: address?.locality?.takeIf { it.isNotBlank() }
                        val district = address?.subAdminArea?.takeIf { it.isNotBlank() }
                            ?: address?.locality?.takeIf { it.isNotBlank() }
                        val city = address?.adminArea?.takeIf { it.isNotBlank() }
                        val country = address?.countryName?.takeIf { it.isNotBlank() }
                        val locationParts = listOfNotNull(
                            neighborhood,
                            district?.takeIf { !it.equals(neighborhood, ignoreCase = true) },
                            city?.takeIf { !it.equals(district, ignoreCase = true) && !it.equals(neighborhood, ignoreCase = true) },
                            country
                        ).distinct()
                        val place = locationParts.joinToString(" / ")
                        val entry = when {
                            road != null && place.isNotBlank() -> "$road — $place"
                            road != null -> road
                            place.isNotBlank() -> "Sokak adı alınamadı — $place"
                            address?.getAddressLine(0)?.isNotBlank() == true -> address.getAddressLine(0)
                            else -> null
                        }
                        if (entry != null && (streetNames.isEmpty() || !streetNames.last().equals(entry, ignoreCase = true))) {
                            streetNames.add(entry)
                        }
                    } catch (_: Exception) {
                        // Geocoding may be unavailable temporarily; keep processing remaining samples.
                    }
                }
            } catch (_: Exception) {
            }

            val summary = if (streetNames.isEmpty()) {
                "Sokak adları harita servisinden alınamadı. GPS rotası haritada kayıtlı; internet bağlantısıyla tekrar denenebilir."
            } else {
                buildString {
                    append("GEÇİLEN GÜZERGÂH")
                    streetNames.forEachIndexed { index, name ->
                        append("\n")
                        append("${index + 1}. ")
                        append(name)
                    }
                }
            }

            runOnUiThread {
                saveStreetSummary(sessionDate, summary)
                if (displayedRouteSessionDate == sessionDate && ::routeStepsText.isInitialized) {
                    routeStepsText.text = summary
                }
                refreshHistory()
            }
        }.start()
    }

    private fun saveStreetSummary(sessionDate: Long, summary: String) {
        val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
        val history = try { JSONArray(prefs.getString("walk_history", "[]")) } catch (_: Exception) { JSONArray() }
        for (i in 0 until history.length()) {
            val session = history.optJSONObject(i) ?: continue
            if (session.optLong("date") == sessionDate) {
                session.put("route_streets", summary)
                break
            }
        }
        prefs.edit().putString("walk_history", history.toString()).apply()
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

            // İlk GPS noktası yeşil başlangıç, son nokta kırmızı bitiş işaretidir.
            val first = points.getJSONObject(0)
            val lastPoint = points.getJSONObject(points.length() - 1)
            fun pointFeature(point: JSONObject): String {
                val pointGeometry = JSONObject().apply {
                    put("type", "Point")
                    put("coordinates", JSONArray().apply {
                        put(point.getDouble("lon"))
                        put(point.getDouble("lat"))
                    })
                }
                return JSONObject().apply {
                    put("type", "Feature")
                    put("geometry", pointGeometry)
                    put("properties", JSONObject())
                }.toString()
            }
            routeStartSource?.setGeoJson(pointFeature(first))
            routeEndSource?.setGeoJson(pointFeature(lastPoint))
            updateDirectionArrows(points)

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


    private fun updateDirectionArrows(points: JSONArray) {
        val source = routeArrowSource ?: return
        try {
            val features = JSONArray()
            var distanceToNextArrow = 100f
            for (i in 0 until points.length() - 1) {
                val a = points.optJSONObject(i) ?: continue
                val b = points.optJSONObject(i + 1) ?: continue
                val startLat = a.optDouble("lat", Double.NaN)
                val startLon = a.optDouble("lon", Double.NaN)
                val endLat = b.optDouble("lat", Double.NaN)
                val endLon = b.optDouble("lon", Double.NaN)
                if (!startLat.isFinite() || !startLon.isFinite() || !endLat.isFinite() || !endLon.isFinite()) continue
                val segment = FloatArray(1)
                Location.distanceBetween(startLat, startLon, endLat, endLon, segment)
                val segmentMeters = segment[0]
                if (segmentMeters < 1f) continue

                val from = Location("route-from").apply { latitude = startLat; longitude = startLon }
                val to = Location("route-to").apply { latitude = endLat; longitude = endLon }
                val rotation = from.bearingTo(to) - 90f
                var travelled = 0f
                while (travelled + distanceToNextArrow <= segmentMeters) {
                    travelled += distanceToNextArrow
                    val fraction = (travelled / segmentMeters).coerceIn(0f, 1f)
                    val geometry = JSONObject().apply {
                        put("type", "Point")
                        put("coordinates", JSONArray().put(startLon + (endLon - startLon) * fraction)
                            .put(startLat + (endLat - startLat) * fraction))
                    }
                    features.put(JSONObject().apply {
                        put("type", "Feature")
                        put("geometry", geometry)
                        put("properties", JSONObject().put("bearing", rotation))
                    })
                    distanceToNextArrow = 100f
                }
                distanceToNextArrow -= (segmentMeters - travelled)
                if (distanceToNextArrow <= 0f) distanceToNextArrow = 100f
            }
            source.setGeoJson(JSONObject().put("type", "FeatureCollection").put("features", features).toString())
        } catch (_: Exception) { }
    }

    private fun clearRouteFromMap() {
        val empty = JSONObject().put("type", "FeatureCollection").put("features", JSONArray()).toString()
        try {
            routeSource?.setGeoJson(empty)
            routeStartSource?.setGeoJson(empty)
            routeEndSource?.setGeoJson(empty)
            routeArrowSource?.setGeoJson(empty)
        } catch (_: Exception) { }
    }

    private fun latestOfflineGpsPoint(): LatLng? {
        return try {
            val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
            val points = JSONArray(prefs.getString("route_points", "[]"))
            if (points.length() == 0) null else {
                val last = points.getJSONObject(points.length() - 1)
                LatLng(last.getDouble("lat"), last.getDouble("lon"))
            }
        } catch (_: Exception) { null }
    }

    private fun moveMapToCurrentLocation() {
        // Konum kaydı GPS_PROVIDER ile yerel olarak yapılıyor; harita da son kaydedilen
        // koordinata taşınır. Böylece bu işlem Google Play Hizmetleri veya internet istemez.
        val point = latestOfflineGpsPoint()
        if (point != null) {
            mapLibreMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(point, 16.0), 900)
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
            // Kullanıcı haritayı parmağıyla kaydırınca kamera otomatik geri sıçramasın.
            component.cameraMode = CameraMode.NONE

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
            statusText.text = "Çevrimiçi sesli asistan için mikrofon izni bekleniyor."
            return
        }
        val connectivity = getSystemService(CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val network = connectivity.activeNetwork
        val capabilities = connectivity.getNetworkCapabilities(network)
        val online = capabilities?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
            capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        if (!online) {
            statusText.text = "Sesli asistan için internet bağlantısı gerekli. GPS takibi çevrimdışı devam ediyor."
            return
        }
        voiceAssistantActive = true
        sugarConfirmedForWalk = false
        threeHourCheckDone = false
        assistantQuestionQueue.clear()
        assistantCurrentQuestion = "greeting"
        val greeting = "Hüseyin amcam merhabalar, nasılsın?"
        statusText.text = "İnternet bağlantılı sesli asistan hazır."
        speak(greeting)
        assistantHandler.postDelayed({
            if (voiceAssistantActive && isWalking) startListeningForAnswer()
        }, (greeting.length * 75L + 1800L).coerceAtLeast(5000L))
    }

    // Üç saatlik tek sağlık kontrolü; eski 60/105 vb. dakika eşikleri kaldırıldı.
    private fun checkAssistantSchedule(elapsedMinutes: Long) {
        if (!voiceAssistantActive || !isWalking || !sugarConfirmedForWalk || threeHourCheckDone) return
        if (elapsedMinutes >= 180L) {
            threeHourCheckDone = true
            assistantCurrentQuestion = "wellbeing"
            val question = "Hüseyin amca, üç saattir yürüyorsun. Kendini nasıl hissediyorsun?"
            statusText.text = "Üç saatlik sağlık kontrolü yapılıyor."
            speak(question)
            assistantHandler.postDelayed({
                if (voiceAssistantActive && isWalking && assistantCurrentQuestion == "wellbeing") {
                    startListeningForAnswer()
                }
            }, (question.length * 65L + 1800L).coerceAtLeast(5000L))
        }
    }

    private fun beginHealthCheck(minute: Int) {
        if (!voiceAssistantActive || !isWalking) return
        assistantCurrentQuestion = "sugar_check"
        val question = "Hüseyin Amca, yürüyüşe çıkmadan önce yanınıza şekerli bir içecek aldınız mı?"
        statusText.text = "Yanında şekerli yiyecek olup olmadığı soruluyor."
        speak(question)
        assistantHandler.postDelayed({
            if (voiceAssistantActive && isWalking && !sugarConfirmedForWalk) startListeningForAnswer()
        }, (question.length * 65L + 1500L).coerceAtLeast(4500L))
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
        speak(question)
        val waitMs = (question.length * 65L + 1300L).coerceAtLeast(3500L)
        assistantHandler.postDelayed({ startListeningForAnswer() }, waitMs)
    }

    private fun startListeningForAnswer() {
        if (!voiceAssistantActive || !isWalking) return
        val connectivity = getSystemService(CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val network = connectivity.activeNetwork
        val capabilities = connectivity.getNetworkCapabilities(network)
        val online = capabilities?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
            capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        if (!online) {
            statusText.text = "İnternet yok. GPS rotası kaydediliyor; sesli asistan bağlantı bekliyor."
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            statusText.text = "Bu telefonda çevrimiçi konuşma tanıma hizmeti bulunamadı."
            return
        }
        try {
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).also { recognizer ->
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) { statusText.text = "Dinliyorum..." }
                    override fun onBeginningOfSpeech() { statusText.text = "Konuşmanızı dinliyorum." }
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() { statusText.text = "Söyledikleriniz işleniyor..." }
                    override fun onError(error: Int) {
                        statusText.text = when (error) {
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                                "İnternet bağlantısı veya çevrimiçi ses hizmeti kullanılamıyor."
                            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                                "Ses anlaşılamadı. Yeniden deneyebilirsiniz."
                            else -> "Ses tanıma hatası ($error)."
                        }
                    }
                    override fun onResults(results: Bundle?) {
                        val answer = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (!answer.isNullOrBlank()) handleAssistantAnswer(answer)
                        else statusText.text = "Konuşma anlaşılamadı."
                    }
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "tr-TR")
                putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
            }
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            statusText.text = "Çevrimiçi sesli asistan başlatılamadı: " + e.message
        }
    }

    private fun handleAssistantAnswer(answer: String) {
        if (!voiceAssistantActive || !isWalking) return
        val cleanAnswer = answer.trim()
        val normalized = cleanAnswer.lowercase(Locale("tr", "TR"))
            .replace("ı", "i")
            .replace("ğ", "g")
            .replace("ü", "u")
            .replace("ş", "s")
            .replace("ö", "o")
            .replace("ç", "c")
        if (cleanAnswer.isBlank()) {
            statusText.text = "Yanıt anlaşılmadı; tekrar dinliyorum."
            assistantHandler.postDelayed({ startListeningForAnswer() }, 900L)
            return
        }

        if (assistantCurrentQuestion == "greeting") {
            val thanks = "İyi olmana sevindim Hüseyin amca, teşekkür ederim."
            speak(thanks)
            assistantHandler.postDelayed({ beginHealthCheck(0) }, 3000L)
            return
        }

        if (assistantCurrentQuestion == "sugar_check") {
            val negative = listOf("hayir", "yok", "almadim", "yanimda degil", "bulunmuyor", "almadim daha")
                .any { normalized.contains(it) }
            val positive = listOf("evet", "var", "aldim", "yanimda", "cantamda", "cebimde", "tamam")
                .any { normalized.contains(it) }

            if (negative) {
                val reminder = "Hüseyin Amca, yanınıza şekerli bir içecek almadan yürüyüşe çıkmanıza müsaade edemem. Oğlunuz Ahmet bana çok kızar. Şimdi lütfen yanınıza şekerli bir içecek alın. İki dakika sonra tekrar aynı soruyu soracağım."
                statusText.text = "Şekerli içecek bekleniyor; iki dakika sonra tekrar sorulacak."
                speak(reminder)
                assistantHandler.postDelayed({
                    if (voiceAssistantActive && isWalking && !sugarConfirmedForWalk) beginHealthCheck(0)
                }, 120_000L)
                return
            }

            if (positive) {
                sugarConfirmedForWalk = true
                val farewell = "Hüseyin amca, hayırlı yürüyüşler. Allah'a emanet ol. Yürüyüşün üç saati geçmesin. Üç saat sonra sana kendini nasıl hissettiğini soracağım."
                statusText.text = "Şekerli yiyecek yanında. Hayırlı yürüyüşler!"
                speak(farewell)
                return
            }

            statusText.text = "Yanıt net anlaşılamadı; tekrar sorulacak."
            assistantHandler.postDelayed({ beginHealthCheck(0) }, 1200L)
            return
        }

        if (assistantCurrentQuestion == "wellbeing") {
            val feelingGood = listOf("iyiyim", "iyi", "normal", "gayet iyi", "sorun yok", "kendimi iyi")
                .any { normalized.contains(it) }
            if (feelingGood) {
                val reply = "İyi hissetmene sevindim Hüseyin amca. Üç saattir yürüyorsun; artık eve dön ve bir şeyler ye."
                statusText.text = "Üç saatlik kontrol tamamlandı."
                speak(reply)
                return
            }
            val reply = "Hüseyin amca, kendini iyi hissetmiyorsan yürümeyi hemen bırak ve güvenli bir yere otur. Acil durum butonuna bas. Önce birinci numarayı ara; ulaşamazsan ikinci numarayı ara. Belirtilerin ağırsa veya bilincin bulanıyorsa 112'den acil yardım iste."
            statusText.text = "Kendini iyi hissetmediğini belirtti; acil yardım ekranı açılıyor."
            speak(reply)
            assistantHandler.postDelayed({
                if (isWalking) showEmergencyDialog("Hüseyin amca üç saatlik kontrolde kendini iyi hissetmediğini söyledi.")
            }, 7000L)
            return
        }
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
            text = "$reason\n\nWhatsApp konumu 1. sıradaki Ahmet numarasına gönderilir. Arama için önce 1. kişiyi, ulaşamazsan 2. kişiyi arayabilirsin."
            textSize = 15f
            setTextColor(Color.DKGRAY)
            setPadding(0, 0, 0, dp(12))
        })
        assistantPhones.forEachIndexed { index, phone ->
            val contactTitle = if (index == 0) "1. ACİL KİŞİ" else "2. ACİL KİŞİ"
            panel.addView(TextView(this).apply {
                text = "$contactTitle  $phone"
                textSize = 14f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(Color.rgb(35, 75, 55))
                setPadding(0, dp(8), 0, dp(4))
            })
            val callButton = Button(this).apply {
                text = if (index == 0) "📞 1. kişiyi ara" else "📞 2. kişiyi ara"
                setOnClickListener {
                    if (index == 0) openFirstEmergencyCall() else openDialer(phone)
                }
            }
            panel.addView(callButton, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50)
            ).apply { bottomMargin = dp(5) })
        }
        val whatsappPrimaryButton = Button(this).apply {
            text = "🟢 WhatsApp ile 1. kişiye konum gönder"
            isAllCaps = false
            setOnClickListener { openWhatsApp(assistantPhones[0], message) }
        }
        panel.addView(whatsappPrimaryButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(52)
        ).apply { topMargin = dp(8) })
        val whatsappSecondaryButton = Button(this).apply {
            text = "🟢 WhatsApp ile 2. kişiye konum gönder"
            isAllCaps = false
            setOnClickListener { openWhatsApp(assistantPhones[1], message) }
        }
        panel.addView(whatsappSecondaryButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(52)
        ).apply { topMargin = dp(6) })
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

    private fun openWhatsAppToPrimary(message: String) {
        openWhatsApp(AppContacts.primaryNumber, message)
    }

    private fun openWhatsApp(phone: String, message: String) {
        try {
            val url = "https://wa.me/${phone.replace("+", "")}?text=${Uri.encode(message)}"
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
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

    private fun exportSelectedDayToGmail() {
        try {
            val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
            val history = try { JSONArray(prefs.getString("walk_history", "[]")) } catch (_: Exception) { JSONArray() }
            val selectedDay = Calendar.getInstance().apply {
                timeInMillis = queryCalendar.timeInMillis
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            val nextDay = selectedDay.timeInMillis + 24L * 60L * 60L * 1000L
            val tracks = StringBuilder()
            var trackCount = 0
            fun appendTrack(name: String, points: JSONArray) {
                if (points.length() < 2) return
                tracks.append("<trk><name>").append(name).append("</name><trkseg>")
                for (i in 0 until points.length()) {
                    val p = points.optJSONObject(i) ?: continue
                    val lat = p.optDouble("lat", Double.NaN)
                    val lon = p.optDouble("lon", Double.NaN)
                    if (!lat.isFinite() || !lon.isFinite()) continue
                    tracks.append("<trkpt lat=\"").append(lat).append("\" lon=\"").append(lon).append("\">")
                    val stamp = p.optLong("time", 0L)
                    if (stamp > 0L) {
                        val formatter = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
                        formatter.timeZone = java.util.TimeZone.getTimeZone("UTC")
                        tracks.append("<time>").append(formatter.format(Date(stamp))).append("</time>")
                    }
                    tracks.append("</trkpt>")
                }
                tracks.append("</trkseg></trk>")
                trackCount++
            }
            for (i in 0 until history.length()) {
                val entry = history.optJSONObject(i) ?: continue
                val date = entry.optLong("date", 0L)
                if (date < selectedDay.timeInMillis || date >= nextDay) continue
                val points = try { JSONArray(entry.optString("route_points", "[]")) } catch (_: Exception) { JSONArray() }
                appendTrack(if (entry.optBoolean("manual", false)) "Manuel yürüyüş" else "Otomatik GPS rotası", points)
            }
            val today = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY,0); set(Calendar.MINUTE,0)
                set(Calendar.SECOND,0); set(Calendar.MILLISECOND,0)
            }
            if (selectedDay.timeInMillis == today.timeInMillis && prefs.getBoolean("walk_service_active", false)) {
                val live = try { JSONArray(prefs.getString("route_points", "[]")) } catch (_: Exception) { JSONArray() }
                appendTrack("Bugünün canlı GPS rotası", live)
            }
            if (trackCount == 0) {
                Toast.makeText(this, "Seçilen gün için gönderilecek en az iki GPS noktası yok.", Toast.LENGTH_LONG).show()
                return
            }
            val dateText = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(selectedDay.timeInMillis))
            val gpx = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><gpx version=\"1.1\" creator=\"Ahmet Walk\" xmlns=\"http://www.topografix.com/GPX/1/1\">$tracks</gpx>"
            val folder = File(cacheDir, "shared_reports").apply { mkdirs() }
            val file = File(folder, "ahmet-walk-$dateText.gpx")
            file.writeText(gpx, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/gpx+xml"
                putExtra(Intent.EXTRA_EMAIL, arrayOf("dalgic.ahmt.35@gmail.com"))
                putExtra(Intent.EXTRA_SUBJECT, "Ahmet Walk rota kaydı - $dateText")
                putExtra(Intent.EXTRA_TEXT, "$dateText tarihli GPS rota kaydım ektedir.")
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, "Gmail ile rota gönder"))
        } catch (e: Exception) {
            Toast.makeText(this, "Rota paylaşımı açılamadı: " + e.message, Toast.LENGTH_LONG).show()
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

    private fun beginManualWalk() {
        if (isWalking) {
            statusText.text = "Manuel yürüyüş zaten devam ediyor."
            return
        }
        val fine = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) {
            requestPermissions(arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ), 100)
            return
        }
        startWalking()
    }

    private fun updateManualWalkButtons() {
        if (!::manualStartButton.isInitialized || !::manualStopButton.isInitialized) return
        manualStartButton.isEnabled = !isWalking
        manualStopButton.isEnabled = isWalking
        manualStartButton.alpha = if (isWalking) 0.45f else 1f
        manualStopButton.alpha = if (isWalking) 1f else 0.45f
    }

    private fun stopManualWalk() {
        if (!isWalking) {
            statusText.text = "Şu anda devam eden bir manuel yürüyüş yok."
            return
        }
        val now = System.currentTimeMillis()
        val durationSeconds = ((now - manualStartTimeMillis) / 1000L).coerceAtLeast(0L)
        val prefs = getSharedPreferences("AhmetWalk", MODE_PRIVATE)
        val points = try {
            JSONArray(prefs.getString("manual_route_points", "[]"))
        } catch (_: Exception) {
            JSONArray()
        }

        var distanceMeters = 0f
        var previous: JSONObject? = null
        for (i in 0 until points.length()) {
            val point = points.optJSONObject(i) ?: continue
            if (previous != null) {
                val segment = FloatArray(1)
                Location.distanceBetween(
                    previous!!.optDouble("lat"), previous!!.optDouble("lon"),
                    point.optDouble("lat"), point.optDouble("lon"), segment
                )
                distanceMeters += segment[0]
            }
            previous = point
        }

        prefs.edit().putBoolean("manual_walk_active", false).apply()
        isWalking = false
        handler.removeCallbacks(updater)
        stopVoiceAssistant()
        mapLibreMap?.locationComponent?.cameraMode = CameraMode.NONE

        // GPS noktası az olsa bile yürüyüşün tarih ve süre kaydı kaybolmasın.
        val averageSpeed = if (durationSeconds > 0L) {
            (distanceMeters / 1000f) / (durationSeconds / 3600f)
        } else 0f
        val session = JSONObject().apply {
            put("date", manualStartTimeMillis)
            put("start_time", manualStartTimeMillis)
            put("end_time", now)
            put("distance_km", distanceMeters / 1000.0)
            put("duration_seconds", durationSeconds)
            put("average_speed", averageSpeed.toDouble())
            put("route_points", points.toString())
            put("gps_point_count", points.length())
            put("automatic", false)
            put("manual", true)
        }
        val history = try { JSONArray(prefs.getString("walk_history", "[]")) } catch (_: Exception) { JSONArray() }
        history.put(session)
        // Her manuel yürüyüşü geçmişte kalıcı olarak tut.
        prefs.edit().putString("walk_history", history.toString()).commit()

        // Tamamlanan yürüyüş geçmişe kaydedilir; canlı harita temizlenir.
        isSavedRouteSelected = false
        displayedRouteSessionDate = -1L
        prefs.edit().putBoolean("hide_live_route", true).apply()
        clearRouteFromMap()
        displayedRouteSessionDate = manualStartTimeMillis
        val durationLabel = String.format(Locale("tr", "TR"), "%02d:%02d:%02d",
            durationSeconds / 3600, (durationSeconds % 3600) / 60, durationSeconds % 60)
        routeStepsText.text = "YÜRÜYÜŞ KAYDI\nSüre: $durationLabel\nMesafe: %.2f km\nGPS noktası: ${points.length()}".format(
            Locale("tr", "TR"), distanceMeters / 1000f
        )
        if (points.length() >= 2) {
            routeStepsText.append("\n\nSokak adları çözümleniyor...")
            analyzeStreetRoute(manualStartTimeMillis, points)
        } else {
            routeStepsText.append("\n\nHaritada çizilecek rota için yeterli GPS noktası alınamadı. Konum izni ve telefonun GPS ayarlarını kontrol et.")
        }
        statusText.text = "Yürüyüş kaydedildi: %.2f km".format(Locale("tr", "TR"), distanceMeters / 1000f)

        // Günlük otomatik takip çalışıyorsa servise dokunma; değilse manuel kayıt sonrası kapat.
        if (!prefs.getBoolean("auto_walk_active", false)) {
            stopService(Intent(this, LocationTrackingService::class.java))
            prefs.edit().putBoolean("walk_service_active", false).apply()
        }
        updateManualWalkButtons()
        refreshHistory()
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
            manualStartTimeMillis = System.currentTimeMillis()
            isSavedRouteSelected = false
            getSharedPreferences("AhmetWalk", MODE_PRIVATE).edit()
                .putBoolean("hide_live_route", false)
                .putBoolean("manual_walk_active", true)
                .putLong("manual_walk_started_at", manualStartTimeMillis)
                .putString("manual_route_points", "[]")
                .apply()
            val intent = Intent(
                this,
                LocationTrackingService::class.java
            )

            startForegroundService(intent)

            // Başlangıçta haritayı mevcut konuma getir ve yürüyüş boyunca kullanıcıyı izle.
            mapLibreMap?.getStyle { style ->
                enableMyLocation(style)
                try {
                    mapLibreMap?.locationComponent?.cameraMode = CameraMode.TRACKING
                } catch (_: Exception) { }
            }
            moveMapToCurrentLocation()

            startTime = SystemClock.elapsedRealtime()
            isWalking = true
            lastAnnouncedHundredMeters = 0
            updateManualWalkButtons()

            statusText.text = "GPS takip başladı! Sesli asistan internet bağlantısı varsa çalışacak."
            startVoiceAssistant()
            handler.removeCallbacks(updater)
            handler.post(updater)

        } catch (e: Exception) {
            getSharedPreferences("AhmetWalk", MODE_PRIVATE).edit().putBoolean("manual_walk_active", false).apply()
            isWalking = false
            updateManualWalkButtons()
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
                statusText.text = "Mikrofon izni verilmedi. GPS takibi çalışmaya devam ediyor."
            }
            return
        }

        if (requestCode == 103) {
            if (grantResults.any { it == PackageManager.PERMISSION_GRANTED }) {
                guideAutomaticTrackingPermissions()
                ensureAutomaticTracking()
                moveMapToCurrentLocation()
            } else {
                statusText.text = "Otomatik GPS kaydı için konum izni gereklidir."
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
            moveMapToCurrentLocation()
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
        val backgroundLocationGranted = android.os.Build.VERSION.SDK_INT < 29 ||
            checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (backgroundLocationGranted) guideAutomaticTrackingPermissions()
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            val alarm = getSystemService(ALARM_SERVICE) as android.app.AlarmManager
            if (alarm.canScheduleExactAlarms()) AutoWalkScheduler.schedule(this)
        }
        ensureAutomaticTracking()
        if (pendingCallFallback) {
            pendingCallFallback = false
            AlertDialog.Builder(this)
                .setTitle("İlk numaraya ulaşabildin mi?")
                .setMessage("Ulaşamadıysan ikinci acil kişiyi arayabilirsin.")
                .setPositiveButton("İkinci kişiyi ara") { _, _ -> openDialer(assistantPhones[1]) }
                .setNegativeButton("Ulaştım", null)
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
        handler.removeCallbacks(automaticMapUpdater)
        stopVoiceAssistant()
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        mapView.onDestroy()
        super.onDestroy()
    }
}
