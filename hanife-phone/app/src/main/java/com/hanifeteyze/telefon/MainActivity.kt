package com.hanifeteyze.telefon

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private data class Person(val id: String, val name: String, val phone: String, val photoUri: String? = null)
    private lateinit var list: LinearLayout
    private var tts: TextToSpeech? = null
    private val prefs by lazy { getSharedPreferences("hanife_contacts", MODE_PRIVATE) }
    private val pickerRequest = 701
    private val permissionRequest = 702
    private val photoPickerRequest = 703
    private var pendingPhotoPersonId: String? = null
    private var pendingCall: Person? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(18, 55, 94)
        window.navigationBarColor = Color.rgb(18, 55, 94)
        tts = TextToSpeech(this, this)
        buildScreen()
        renderPeople()
        requestPermissionsIfNeeded()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(Color.rgb(242, 246, 250))
        }
        val header = TextView(this).apply {
            text = "❤️"
            textSize = 30f
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(8))
        }
        root.addView(header, LinearLayout.LayoutParams(-1, dp(54)))
        val add = TextView(this).apply {
            text = "➕"
            textSize = 28f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded(Color.rgb(24, 76, 126), dp(18))
            contentDescription = "Kişi ekle"
            setOnClickListener { choosePerson() }
        }
        root.addView(add, LinearLayout.LayoutParams(-1, dp(54)).apply {
            bottomMargin = dp(8)
        })
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius.toFloat()
    }

    private fun people(): MutableList<Person> {
        val raw = prefs.getString("selected", "[]") ?: "[]"
        return try {
            val a = org.json.JSONArray(raw)
            MutableList(a.length()) { i ->
                val o = a.getJSONObject(i)
                Person(o.getString("id"), o.getString("name"), o.getString("phone"), o.optString("photoUri").takeIf { it.isNotBlank() })
            }
        } catch (_: Exception) { mutableListOf() }
    }

    private fun savePeople(items: List<Person>) {
        val a = org.json.JSONArray()
        items.take(15).forEach {
            a.put(org.json.JSONObject().put("id", it.id).put("name", it.name).put("phone", it.phone).put("photoUri", it.photoUri ?: ""))
        }
        prefs.edit().putString("selected", a.toString()).apply()
    }

    private fun choosePerson() {
        if (people().size >= 15) {
            speak("On beş kişi tamamlandı. Bir kişiyi değiştirmek için uygulama verilerini silmeyin; Ahmet'ten yardım isteyin.")
            return
        }
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), permissionRequest)
            return
        }
        startActivityForResult(Intent(Intent.ACTION_PICK, ContactsContract.Contacts.CONTENT_URI), pickerRequest)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == photoPickerRequest && resultCode == RESULT_OK && data?.data != null) {
            val selectedUri = data.data!!
            val personId = pendingPhotoPersonId
            pendingPhotoPersonId = null
            if (personId != null) {
                try {
                    contentResolver.takePersistableUriPermission(selectedUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (_: Exception) {}
                val updated = people().map { if (it.id == personId) it.copy(photoUri = selectedUri.toString()) else it }
                savePeople(updated)
                renderPeople()
                speak("Fotoğraf eklendi.")
            }
            return
        }
        if (requestCode != pickerRequest || resultCode != RESULT_OK || data?.data == null) return
        val contactUri = data.data!!
        val id = contactUri.lastPathSegment ?: return
        var name = ""
        var phone = ""
        contentResolver.query(contactUri, arrayOf(ContactsContract.Contacts.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) name = it.getString(0).orEmpty()
        }
        contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID + "=?",
            arrayOf(id), null
        )?.use { if (it.moveToFirst()) phone = it.getString(0).orEmpty() }
        if (name.isBlank() || phone.isBlank()) {
            speak("Bu kişinin telefon numarası bulunamadı.")
            return
        }
        val current = people()
        if (current.any { it.id == id }) {
            speak("Bu kişi zaten eklendi.")
            return
        }
        current.add(Person(id, name, phone))
        savePeople(current)
        renderPeople()
        speak(if (current.size == 15) "Kişi listeniz hazır. Fotoğrafa dokununca ismini söyleyeceğim." else "Kişi eklendi.")
    }

    private fun renderPeople() {
        list.removeAllViews()
        people().forEach { person ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(10), dp(8), dp(10))
                background = rounded(Color.WHITE, dp(16))
            }
            val photo = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageResource(android.R.drawable.sym_def_app_icon)
                person.photoUri?.let { saved ->
                    try { setImageURI(Uri.parse(saved)) } catch (_: Exception) {}
                }
                try {
                    if (person.photoUri == null) {
                        val uri = Uri.withAppendedPath(
                            ContactsContract.Contacts.CONTENT_URI.buildUpon().appendPath(person.id).build(),
                            ContactsContract.Contacts.Photo.CONTENT_DIRECTORY
                        )
                        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it)?.let(::setImageBitmap) }
                    }
                } catch (_: Exception) {}
                contentDescription = person.name
                setOnClickListener { showContactActions(person) }
                setOnLongClickListener {
                    choosePhoto(person.id)
                    true
                }
            }
            card.addView(photo, LinearLayout.LayoutParams(-1, dp(368)))
            val photoHint = TextView(this).apply {
                text = "📷 Fotoğraf ekle"
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(Color.DKGRAY)
                setPadding(0, dp(5), 0, dp(3))
                setOnClickListener { choosePhoto(person.id) }
            }
            card.addView(photoHint, LinearLayout.LayoutParams(-1, -2))
            val name = TextView(this).apply {
                text = person.name
                textSize = 18f
                gravity = Gravity.CENTER
                setTextColor(Color.rgb(25, 52, 82))
                maxLines = 2
                setOnClickListener { speak("${person.name}. ${person.name} kişisini aramak üzeresiniz.") }
                setPadding(0, dp(2), 0, dp(8))
            }
            card.addView(name, LinearLayout.LayoutParams(-1, -2))

            list.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(9) })
        }
        if (people().isEmpty()) {
            speak("Aranacak kişileri eklemek için üstteki artı işaretine dokunun.")
        }
    }

    private fun showContactActions(person: Person) {
        val dialog = Dialog(this)
        val screen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(Color.rgb(242, 246, 250))
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val topSpacer = View(this)
        topBar.addView(topSpacer, LinearLayout.LayoutParams(0, dp(56), 1f))
        val back = TextView(this).apply {
            text = "←"
            textSize = 36f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded(Color.rgb(24, 76, 126), dp(12))
            contentDescription = "Geri dön"
            setOnClickListener { dialog.dismiss() }
        }
        topBar.addView(back, LinearLayout.LayoutParams(dp(64), dp(56)))
        screen.addView(topBar, LinearLayout.LayoutParams(-1, dp(56)).apply {
            bottomMargin = dp(6)
        })

        val photo = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageResource(android.R.drawable.sym_def_app_icon)
            person.photoUri?.let { saved ->
                try { setImageURI(Uri.parse(saved)) } catch (_: Exception) {}
            }
            try {
                if (person.photoUri == null) {
                    val uri = Uri.withAppendedPath(
                        ContactsContract.Contacts.CONTENT_URI.buildUpon().appendPath(person.id).build(),
                        ContactsContract.Contacts.Photo.CONTENT_DIRECTORY
                    )
                    contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it)?.let(::setImageBitmap) }
                }
            } catch (_: Exception) {}
            contentDescription = person.name
        }
        screen.addView(photo, LinearLayout.LayoutParams(-1, 0, 1f))

        val name = TextView(this).apply {
            text = person.name
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(25, 52, 82))
            setPadding(dp(4), dp(8), dp(4), dp(8))
        }
        screen.addView(name, LinearLayout.LayoutParams(-1, dp(58)))

        val call = TextView(this).apply {
            text = "☎\\nTELEFONLA ARA"
            textSize = 27f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded(Color.rgb(22, 151, 76), dp(14))
            contentDescription = "Telefonla ara"
            setOnClickListener {
                dialog.dismiss()
                makePhoneCall(person)
            }
        }
        screen.addView(call, LinearLayout.LayoutParams(-1, 0, 1f).apply {
            topMargin = dp(8)
            bottomMargin = dp(8)
        })

        val video = TextView(this).apply {
            text = "📹\\nWHATSAPP GÖRÜNTÜLÜ ARA"
            textSize = 23f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded(Color.rgb(37, 211, 102), dp(14))
            contentDescription = "WhatsApp görüntülü ara"
            setOnClickListener {
                dialog.dismiss()
                startVideoCall(person)
            }
        }
        screen.addView(video, LinearLayout.LayoutParams(-1, 0, 1f))

        dialog.setContentView(screen)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        dialog.window?.setLayout(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT
        )
    }

    private fun choosePhoto(personId: String) {
        pendingPhotoPersonId = personId
        val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(pick, photoPickerRequest)
    }

    private fun makePhoneCall(person: Person) {
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            pendingCall = person
            requestPermissions(arrayOf(Manifest.permission.CALL_PHONE), permissionRequest)
            return
        }
        speak("${person.name} kişisini arıyorsunuz.")
        try {
            startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(person.phone))))
        } catch (_: Exception) { speak("Telefon araması başlatılamadı.") }
    }

    private fun startVideoCall(person: Person) {
        speak("İnternet açılsın mı?")
        if (MobileDataAccessibilityService.instance == null) {
            AlertDialog.Builder(this)
                .setMessage("Bu özelliğin çalışması için Hanife Teyze Telefon erişilebilirlik iznini bir kez açmalısınız.")
                .setPositiveButton("İzni aç") { _, _ ->
                    try {
                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    } catch (_: Exception) {
                        speak("Erişilebilirlik ayarları açılamadı.")
                    }
                }
                .setNegativeButton("Vazgeç", null)
                .show()
            return
        }

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(8))
            gravity = Gravity.CENTER
        }
        val prompt = TextView(this).apply {
            text = "İnternet açılsın mı?\n\nSağa kaydır"
            textSize = 23f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(25, 52, 82))
        }
        panel.addView(prompt, LinearLayout.LayoutParams(-1, -2))
        val slider = SeekBar(this).apply {
            max = 100
            progress = 0
        }
        panel.addView(slider, LinearLayout.LayoutParams(-1, dp(72)))
        val dialog = AlertDialog.Builder(this)
            .setView(panel)
            .setNegativeButton("İptal") { _, _ -> speak("İşlem iptal edildi.") }
            .create()
        var submitted = false
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser && progress >= 95 && !submitted) {
                    submitted = true
                    dialog.dismiss()
                    speak("Mobil veri açılıyor. WhatsApp hazırlanıyor.")
                    MobileDataAccessibilityService.instance?.enableDataThenOpenWhatsApp(person.phone, person.name)
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                if (!submitted) slider.progress = 0
            }
        })
        dialog.show()
    }

    private fun launchWhatsApp(person: Person) {
        var number = person.phone.filter { it.isDigit() }
        if (number.startsWith("00")) number = number.drop(2)
        else if (number.startsWith("0")) number = "90" + number.drop(1)
        else if (number.length == 10) number = "90" + number
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$number")).apply {
                setPackage("com.whatsapp")
            }
            startActivity(intent)
            speak("${person.name} kişisinin WhatsApp sohbeti açıldı. Görüntülü arama için kamera düğmesine dokunun.")
        } catch (_: Exception) { speak("WhatsApp açılamadı. Telefonda WhatsApp kurulu olmayabilir.") }
    }

    private fun speak(message: String) {
        tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "hanife_" + System.currentTimeMillis())
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) tts?.language = Locale("tr", "TR")
    }

    private fun requestPermissionsIfNeeded() {
        val missing = mutableListOf<String>()
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED)
            missing.add(Manifest.permission.READ_CONTACTS)
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED)
            missing.add(Manifest.permission.CALL_PHONE)
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), permissionRequest)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == permissionRequest) {
            if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
                pendingCall?.let { pendingCall = null; makePhoneCall(it) }
            } else speak("Uygulamanın çalışması için gerekli izinleri vermeniz gerekiyor.")
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        super.onDestroy()
    }
}
