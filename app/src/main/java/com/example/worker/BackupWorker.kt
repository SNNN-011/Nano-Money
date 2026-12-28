package com.example.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.util.SecureLog
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.util.AutoBackupConsent
import com.example.util.BackupHelper
import com.example.util.GoogleDriveHelper

class BackupWorker(context: Context, workerParams: WorkerParameters) : CoroutineWorker(context, workerParams) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        val owner = inputData.getString("owner") ?: return Result.success()
        if (!AutoBackupConsent.permits(context, owner)) return Result.success()
        val result = GoogleDriveHelper.backup(context, owner, automatic = true)
        if (!AutoBackupConsent.permits(context, owner)) return Result.success()
        val success = result is GoogleDriveHelper.DriveResult.Success
        com.example.util.SecurePrefsHelper.getEncryptedPrefs(context, "app_security_prefs").edit()
            .putString("last_auto_backup_drive_status", if (success) "Sukses" else "Gagal")
            .putLong("last_auto_backup_drive_time", System.currentTimeMillis()).apply()
        if (!success && runAttemptCount < 3) return Result.retry()
        runCatching {
            if (success) showSuccessNotification(context, "Catbit", "Berhasil")
            else showFailureNotification(context)
        }
        return if (success) Result.success() else Result.failure()
    }

    private fun showFailureNotification(context: Context) {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "backup_failure_notifications"

        val channel = NotificationChannel(
            channelId,
            "Kegagalan Pencadangan Otomatis",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Memberitahu jika pencadangan otomatis ke Google Drive gagal dilakukan."
        }
        notificationManager.createNotificationChannel(channel)

        val clickIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            action = "com.example.DRIVE"
        }
        val pendingIntentFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getActivity(context, 1002, clickIntent, pendingIntentFlags)

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(com.example.R.drawable.ic_catbit_status)
            .setContentTitle("Pencadangan Otomatis Gagal ⚠️")
            .setContentText("Cadangan ke Google Drive gagal. Ketuk untuk membuka aplikasi dan mencadangkan secara manual.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("Cadangan belum tersimpan. Ketuk untuk memeriksa Google Drive."))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(1002, notification)
    }

    private fun showSuccessNotification(context: Context, fileName: String, driveStatus: String) {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "backup_success_notifications"

        val channel = NotificationChannel(
            channelId,
            "Pencadangan Otomatis Berhasil",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Memberitahu jika pencadangan otomatis telah berhasil dilakukan."
        }
        notificationManager.createNotificationChannel(channel)

        val clickIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            action = "com.example.DRIVE"
        }
        val pendingIntentFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getActivity(context, 1001, clickIntent, pendingIntentFlags)

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(com.example.R.drawable.ic_catbit_status)
            .setContentTitle("Pencadangan Otomatis Berhasil ✅")
            .setContentText("Cadangan $fileName. Google Drive: $driveStatus")
            .setStyle(NotificationCompat.BigTextStyle().bigText("Pencadangan otomatis berhasil diselesaikan.\n\n• Berkas cadangan: $fileName\n• Google Drive: $driveStatus"))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(1001, notification)
    }
}
