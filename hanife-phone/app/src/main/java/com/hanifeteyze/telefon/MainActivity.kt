package com.hanifeteyze.telefon

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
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
    private var pendingEditPersonId: String? = null
    private var pendingCall: Person? = null
    private var activeCallButton: View? = null
    private var pendingRevealButton: View? = null
    private var pendingRevealUtteranceId: String? = null
    private var callInProgress = false
    private var callScreenPausedApp = false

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
            bottomMargin = dp(6)
        })
        val manage = TextView(this).apply {
            text = "✏️  Kişileri düzenle / sil"
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = rounded(Color.rgb(76, 91, 108), dp(14))
            setOnClickListener { showManagePeople() }
        }
        root.addView(manage, LinearLayout.LayoutParams(-1, dp(48)).apply {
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
        items.take(40).forEach {
            a.put(org.json.JSONObject().put("id", it.id).put("name", it.name).put("phone", it.phone).put("photoUri", it.photoUri ?: ""))
        }
        prefs.edit().putString("selected", a.toString()).apply()
    }

    private fun choosePerson() {
        if (people().size >= 40) {
            speak("Kırk kişilik kapasite doldu.")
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
        if (requestCode != pickerRequest) return
        if (resultCode != RESULT_OK || data?.data == null) {
            pendingEditPersonId = null
            return
        }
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
        val editingId = pendingEditPersonId
        pendingEditPersonId = null
        if (current.any { it.id == id && it.id != editingId }) {
            speak("Bu kişi zaten eklendi.")
            return
        }
        if (editingId != null) {
            val index = current.indexOfFirst { it.id == editingId }
            if (index >= 0) current[index] = Person(id, name, phone)
            else current.add(Person(id, name, phone))
            savePeople(current)
            renderPeople()
            speak("Kişi bilgileri değiştirildi.")
        } else {
            current.add(Person(id, name, phone))
            savePeople(current)
            renderPeople()
            speak(if (current.size == 40) "Kırk kişilik listeniz hazır." else "Kişi eklendi.")
        }
    }

    private fun showManagePeople() {
        val current = people()
        if (current.isEmpty()) {
            speak("Düzenlenecek kayıtlı kişi yok.")
            return
        }
        val labels = current.map { it.name }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Düzenlemek istediğin kişiyi seç")
            .setItems(labels) { _, which -> showPersonActions(current[which]) }
            .setNegativeButton("Kapat", null)
            .show()
    }

    private fun showPersonActions(person: Person) {
        val actions = arrayOf("Telefon kişisini değiştir", "Fotoğrafı değiştir", "Kişiyi sil")
        AlertDialog.Builder(this)
            .setTitle(person.name)
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> {
                        pendingEditPersonId = person.id
                        startActivityForResult(Intent(Intent.ACTION_PICK, ContactsContract.Contacts.CONTENT_URI), pickerRequest)
                    }
                    1 -> choosePhoto(person.id)
                    2 -> AlertDialog.Builder(this)
                        .setTitle("Kişi silinsin mi?")
                        .setMessage("${person.name} kayıtlı kişilerden silinecek.")
                        .setNegativeButton("Vazgeç", null)
                        .setPositiveButton("Sil") { _, _ ->
                            savePeople(people().filterNot { it.id == person.id })
                            renderPeople()
                            speak("Kişi silindi.")
                        }
                        .show()
                }
            }
            .setNegativeButton("Geri", null)
            .show()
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
            val photoFrame = FrameLayout(this)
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
            val callButton = TextView(this).apply {
                text = "☎"
                textSize = 29f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                background = rounded(Color.rgb(210, 35, 45), dp(12))
                contentDescription = "${person.name} kişisini telefonla ara"
                visibility = View.GONE
                elevation = dp(8).toFloat()
                setOnClickListener {
                    visibility = View.GONE
                    if (activeCallButton === this) activeCallButton = null
                    pendingRevealButton = null
                    pendingRevealUtteranceId = null
                    makePhoneCall(person)
                }
            }
            photo.setOnClickListener { announceContactForCall(person, callButton) }
            photo.setOnLongClickListener {
                choosePhoto(person.id)
                true
            }
            photoFrame.addView(photo, FrameLayout.LayoutParams(-1, dp(368)))
            photoFrame.addView(callButton, FrameLayout.LayoutParams(dp(52), dp(52), Gravity.BOTTOM or Gravity.END).apply {
                rightMargin = dp(10)
                bottomMargin = dp(10)
            })
            card.addView(photoFrame, LinearLayout.LayoutParams(-1, dp(368)))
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
                setOnClickListener { speak("Hanife teyzem, şu anda ${person.name} kişisini aramak üzeresin. Eğer ${person.name} kişisini aramak istiyorsan sağ alt köşedeki kırmızı telefon ikonuna basarak arayabilirsin.") }
                setPadding(0, dp(2), 0, dp(8))
            }
            card.addView(name, LinearLayout.LayoutParams(-1, -2))

            list.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(9) })
        }
    }

    private fun announceContactForCall(person: Person, callButton: View) {
        activeCallButton?.visibility = View.GONE
        activeCallButton = callButton
        callButton.visibility = View.GONE
        val utteranceId = "select_call_${person.id}_${System.currentTimeMillis()}"
        pendingRevealButton = callButton
        pendingRevealUtteranceId = utteranceId
        tts?.speak(
            "${person.name}. ${person.name} kişisini aramak üzeresiniz.",
            TextToSpeech.QUEUE_FLUSH,
            null,
            utteranceId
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
        try {
            callInProgress = true
            callScreenPausedApp = false
            startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(person.phone))))
        } catch (_: Exception) {
            callInProgress = false
            speak("Telefon araması başlatılamadı.")
        }
    }

    private fun speak(message: String) {
        tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "hanife_" + System.currentTimeMillis())
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("tr", "TR")
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}

                override fun onDone(utteranceId: String?) {
                    if (utteranceId != null && utteranceId == pendingRevealUtteranceId) {
                        runOnUiThread {
                            if (utteranceId == pendingRevealUtteranceId) {
                                pendingRevealButton?.visibility = View.VISIBLE
                                pendingRevealButton = null
                                pendingRevealUtteranceId = null
                            }
                        }
                    }
                }

                override fun onError(utteranceId: String?) {
                    if (utteranceId == pendingRevealUtteranceId) {
                        runOnUiThread {
                            pendingRevealButton = null
                            pendingRevealUtteranceId = null
                        }
                    }
                }
            })
            speak("Hanife teyzem, hoş geldin. Aramak istediğin kişiyi resimlerin üstüne dokunarak kim olduklarını bulabilirsin.")
        }
    }

    override fun onPause() {
        if (callInProgress) callScreenPausedApp = true
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (callInProgress && callScreenPausedApp) {
            callInProgress = false
            callScreenPausedApp = false
            finish()
        }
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
