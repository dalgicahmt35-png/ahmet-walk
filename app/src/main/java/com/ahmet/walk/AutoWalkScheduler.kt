package com.ahmet.walk

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.core.app.NotificationCompat
import java.util.Calendar

object AutoWalkScheduler {
    const val ACTION_START = "com.ahmet.walk.AUTO_WALK_START"
    const val ACTION_STOP = "com.ahmet.walk.AUTO_WALK_STOP"
    private const val START_ID = 6101
    private const val STOP_ID = 6102

    fun schedule(context: Context) {
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        scheduleOne(context, alarm, ACTION_START, START_ID, 6, 0)
        scheduleOne(context, alarm, ACTION_STOP, STOP_ID, 22, 30)
    }

    private fun scheduleOne(context: Context, alarm: AlarmManager, action: String, id: Int, hour: Int, minute: Int) {
        val now = System.currentTimeMillis()
        val at = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= now) add(Calendar.DAY_OF_YEAR, 1)
        }.timeInMillis
        val intent = Intent(context, AutoWalkReceiver::class.java).setAction(action)
        val pending = PendingIntent.getBroadcast(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && alarm.canScheduleExactAlarms()) {
            alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        } else {
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }
    }

    fun cancel(context: Context) {
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        listOf(ACTION_START to START_ID, ACTION_STOP to STOP_ID).forEach { (action, id) ->
            val pending = PendingIntent.getBroadcast(context, id, Intent(context, AutoWalkReceiver::class.java).setAction(action), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            alarm.cancel(pending)
        }
    }
}

class AutoWalkReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> {
                // A reboot kills the old service without onDestroy; clear its stale running flag.
                context.getSharedPreferences("AhmetWalk", Context.MODE_PRIVATE).edit()
                    .putBoolean("walk_service_active", false).apply()
                AutoWalkScheduler.schedule(context)
                val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                val minute = Calendar.getInstance().get(Calendar.MINUTE)
                if ((hour > 6 || (hour == 6 && minute >= 0)) && (hour < 22 || (hour == 22 && minute < 30))) startIfAllowed(context)
            }
            AutoWalkScheduler.ACTION_START -> {
                startIfAllowed(context)
                AutoWalkScheduler.schedule(context)
            }
            AutoWalkScheduler.ACTION_STOP -> {
                context.stopService(Intent(context, LocationTrackingService::class.java))
                context.getSharedPreferences("AhmetWalk", Context.MODE_PRIVATE).edit()
                    .putBoolean("auto_walk_active", false).apply()
                AutoWalkScheduler.schedule(context)
            }
        }
    }

    private fun startIfAllowed(context: Context) {
        val prefs = context.getSharedPreferences("AhmetWalk", Context.MODE_PRIVATE)
        if (prefs.getBoolean("walk_service_active", false)) return
        val fine = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val background = Build.VERSION.SDK_INT < 29 || androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_BACKGROUND_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!fine || !background) {
            notify(context, "Konum izni gerekli", "Otomatik takip için Ahmet Walk konum iznini 'Her zaman izin ver' olarak ayarlamalısın.")
            return
        }
        try {
            context.getSharedPreferences("AhmetWalk", Context.MODE_PRIVATE).edit()
                .putBoolean("auto_walk_active", true)
                .putBoolean("walk_service_active", true)
                .apply()
            val service = Intent(context, LocationTrackingService::class.java).putExtra("auto_tracking", true)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(service) else context.startService(service)
        } catch (_: Exception) {
            context.getSharedPreferences("AhmetWalk", Context.MODE_PRIVATE).edit().putBoolean("walk_service_active", false).apply()
            notify(context, "Otomatik takip başlatılamadı", "Telefonun pil veya arka plan kısıtlamalarını kontrol et.")
        }
    }

    private fun notify(context: Context, title: String, message: String) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(NotificationChannel("auto_walk_setup", "Otomatik yürüyüş takibi", NotificationManager.IMPORTANCE_HIGH))
        val n = NotificationCompat.Builder(context, "auto_walk_setup")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title).setContentText(message).setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setAutoCancel(true).build()
        try { manager.notify(6103, n) } catch (_: SecurityException) { }
    }
}