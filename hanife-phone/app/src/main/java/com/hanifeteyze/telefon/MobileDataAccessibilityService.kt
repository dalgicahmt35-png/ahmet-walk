package com.hanifeteyze.telefon

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

class MobileDataAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile var instance: MobileDataAccessibilityService? = null
            private set
    }

    private val handler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    fun enableDataThenOpenWhatsApp(phone: String, personName: String) {
        performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
        handler.postDelayed({
            val tile = findMobileDataTile(rootInActiveWindow)
            if (tile != null) {
                val description = (tile.text?.toString().orEmpty() + " " +
                    tile.contentDescription?.toString().orEmpty()).lowercase()
                val alreadyOn = tile.isChecked ||
                    description.contains("açık") || description.contains("on")
                if (!alreadyOn) {
                    val target = if (tile.isCheckable) tile else clickableParent(tile)
                    target?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                }
            } else {
                Toast.makeText(this, "Mobil veri düğmesi bulunamadı. Telefon ayarlarını kontrol edin.", Toast.LENGTH_LONG).show()
            }
            handler.postDelayed({
                performGlobalAction(GLOBAL_ACTION_BACK)
                handler.postDelayed({
                    openWhatsApp(phone, personName)
                }, 700)
            }, 1800)
        }, 1400)
    }

    private fun findMobileDataTile(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (root == null) return null
        val label = (root.text?.toString().orEmpty() + " " +
            root.contentDescription?.toString().orEmpty()).lowercase()
        if ((label.contains("mobil veri") || label.contains("mobile data") ||
                label.contains("cellular data")) &&
            (root.isCheckable || root.isClickable || label.contains("açık") ||
                label.contains("kapalı") || label.contains("on") || label.contains("off"))) {
            return root
        }
        for (i in 0 until root.childCount) {
            val found = findMobileDataTile(root.getChild(i))
            if (found != null) return found
        }
        return null
    }

    private fun clickableParent(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var parent = node.parent
        repeat(4) {
            if (parent == null) return null
            if (parent.isClickable) return parent
            parent = parent.parent
        }
        return null
    }

    private fun openWhatsApp(rawPhone: String, personName: String) {
        var number = rawPhone.filter { it.isDigit() }
        if (number.startsWith("00")) number = number.drop(2)
        else if (number.startsWith("0")) number = "90" + number.drop(1)
        else if (number.length == 10) number = "90" + number
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$number")).apply {
                setPackage("com.whatsapp")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "$personName için WhatsApp açılamadı.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
