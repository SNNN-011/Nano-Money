package com.example.receiver

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.util.NotificationScheduler

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Aksi sistem (reboot / ganti zona waktu / ganti tanggal): cukup pasang
        // ulang alarm dari prefs, jangan munculkan notifikasi.
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED -> {
                NotificationScheduler.scheduleDailyAlarm(context)
                return
            }
        }

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "daily_financial_reminder"
        
        val channel = NotificationChannel(
            channelId,
            "Pengingat Harian Keuangan",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Mengingatkan untuk mencatat pemasukan dan pengeluaran harian Anda."
        }
        notificationManager.createNotificationChannel(channel)
        
        val clickIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            action = "com.example.CATAT"
        }
        val pendingIntentFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getActivity(context, 0, clickIntent, pendingIntentFlags)
        
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(com.example.R.drawable.ic_catbit_status)
            .setContentTitle("Ada yang mau dicatat?")
            .setContentText("Buka Catbit untuk mencatat transaksi hari ini.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()
            
        if (context.getSharedPreferences("reminder_prefs", 0).getBoolean("reminder_enabled", false) &&
            notificationManager.areNotificationsEnabled()) notificationManager.notify(1003, notification)
        
        // Reschedule for tomorrow
        NotificationScheduler.scheduleDailyAlarm(context)
    }
}
