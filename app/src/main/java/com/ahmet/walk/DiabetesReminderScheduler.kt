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
import androidx.core.app.NotificationManagerCompat
import java.util.Calendar

object DiabetesReminderScheduler {
    private data class Slot(val hour: Int, val minute: Int, val period: String, val finalCheck: Boolean = false, val dailyReport: Boolean = false)
    private val slots = listOf(
        Slot(7, 0, "Sabah"),
        Slot(12, 0, "Öğle"),
        Slot(18, 0, "Akşam"),
        Slot(22, 0, "Gece"),
        Slot(23, 0, "Gün sonu raporu", false, true)
    )

    fun scheduleDaily(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        slots.forEachIndexed { index, slot ->
            val time = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, slot.hour)
                set(Calendar.MINUTE, slot.minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
            }.timeInMillis
            val intent = Intent(context, DiabetesReminderReceiver::class.java).apply {
                action = "com.ahmet.walk.DIABETES_REMINDER"
                putExtra("period", slot.period)
                putExtra("final_check", slot.finalCheck)
                putExtra("daily_report", slot.dailyReport)
                putExtra("slot_id", index)
            }
            val pending = PendingIntent.getBroadcast(
                context, 7300 + index, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pending)
        }
    }
}

class DiabetesReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            DiabetesReminderScheduler.scheduleDaily(context)
            return
        }
        val period = intent.getStringExtra("period") ?: "Günlük"
        val finalCheck = intent.getBooleanExtra("final_check", false)
        val dailyReport = intent.getBooleanExtra("daily_report", false)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel("diabetes_daily", "Diyabet hatırlatmaları", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val target = if (dailyReport) DailyReportActivity::class.java else ScheduledDiabetesActivity::class.java
        val open = Intent(context, target).apply {
            putExtra("period", period)
            putExtra("final_check", finalCheck)
            putExtra("daily_report", dailyReport)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            context, 8400 + intent.getIntExtra("slot_id", 0), open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val body = when {
            finalCheck -> "Sabah, öğle, akşam ve gece ölçüm/insülin kayıtlarında eksik var mı kontrol et."
            period == "Gece" -> "Kan şekerini ölçmeyi ve doktorunun belirlediği plana göre insülinini kontrol etmeyi unutma."
            else -> "$period kan şekerini ölç ve doktorunun belirlediği plana göre insülin bilgini kaydet."
        }
        val notification = NotificationCompat.Builder(context, "diabetes_daily")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(if (dailyReport) "Saat 23.00 günlük raporun" else if (finalCheck) "Gün sonu diyabet kontrolü" else "$period diyabet hatırlatması")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(8400 + intent.getIntExtra("slot_id", 0), notification)
        } catch (_: SecurityException) { }
        DiabetesReminderScheduler.scheduleDaily(context)
    }
}
