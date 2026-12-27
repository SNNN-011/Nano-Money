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

/**
 * Pencadangan otomatis.
 *
 * Sejak cadangan lokal dihapus, alurnya: buat ZIP di cache -> unggah ke
 * Google Drive -> hapus ZIP dari perangkat. Tidak ada berkas cadangan yang
 * tersisa di penyimpanan lokal.
 */
class BackupWorker(
    context: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(context, workerParams) {

    override suspend fun doWork(): Result {
        SecureLog.d("BackupWorker", "Memulai pencadangan otomatis via WorkManager... Attempt: $runAttemptCount")
        val context = applicationContext
        val securityPrefs = com.example.util.SecurePrefsHelper.getEncryptedPrefs(context, "app_security_prefs")
        // Check the same opt-in as the UI, including jobs already queued at opt-out.
        val owner = AutoBackupConsent.owner(context, securityPrefs) ?: return Result.success()
        val now = System.currentTimeMillis()
        // Do not build a full snapshot when no encrypted upload is possible.
        if (GoogleDriveHelper.getConnectedDriveAccount(context) == null) {
            securityPrefs.edit()
                .putString("last_auto_backup_drive_status", "Tidak Aktif (Google Drive belum terhubung)")
                .putLong("last_auto_backup_drive_time", 0L).apply()
            return Result.success()
        }
        if (com.example.util.DriveBackupEncryption.recoveryPhrase(context) == null) {
            securityPrefs.edit().putString("last_auto_backup_drive_status", "Gagal")
                .putLong("last_auto_backup_drive_time", now).apply()
            showFailureNotification(context)
            return if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
        var shouldRetry = false
        var failed = false
        try {
            when (val result = BackupHelper.performBackup(context)) {
                is BackupHelper.BackupResult.Success -> {
                    val backupFile = result.file
                    SecureLog.d("BackupWorker", "ZIP cadangan otomatis dibuat: ${backupFile.name}")
                    try {
                        securityPrefs.edit()
                            .putString("last_auto_backup_local_status", "Sukses (${backupFile.name})")
                            .putLong("last_auto_backup_local_time", now)
                            .apply()

                        val isDriveBackupEnabled = AutoBackupConsent.owner(context, securityPrefs) == owner
                        var driveStatus: String
                        if (isDriveBackupEnabled && GoogleDriveHelper.getConnectedDriveAccount(context) != null) {
                            try {
                                when (val uploadRes = GoogleDriveHelper.uploadBackupToDrive(context, backupFile, automaticOwner = owner)) {
                                    is GoogleDriveHelper.DriveResult.Success -> {
                                        SecureLog.d("BackupWorker", "Unggah otomatis cadangan ke Google Drive sukses: fileId=${uploadRes.data}")
                                        securityPrefs.edit()
                                            .putString("last_auto_backup_drive_status", "Sukses")
                                            .putLong("last_auto_backup_drive_time", now)
                                            .apply()
                                        driveStatus = "Berhasil"
                                    }
                                    is GoogleDriveHelper.DriveResult.Error -> {
                                        SecureLog.e("BackupWorker", "Gagal mengunggah otomatis cadangan ke Google Drive: ${uploadRes.message}")
                                        securityPrefs.edit()
                                            .putString("last_auto_backup_drive_status", "Gagal")
                                            .putLong("last_auto_backup_drive_time", now)
                                            .apply()
                                        driveStatus = "Gagal"
                                        if (runAttemptCount < 3) {
                                            shouldRetry = true
                                        }
                                    }
                                }
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (uploadException: Exception) {
                                SecureLog.e("BackupWorker", "Terganggu saat mencoba mengunggah otomatis ke Google Drive", uploadException)
                                securityPrefs.edit()
                                    .putString("last_auto_backup_drive_status", "Gagal")
                                    .putLong("last_auto_backup_drive_time", now)
                                    .apply()
                                driveStatus = "Gagal"
                                if (runAttemptCount < 3) {
                                    shouldRetry = true
                                }
                            }
                        } else {
                            if (!isDriveBackupEnabled) {
                                securityPrefs.edit()
                                    .putString("last_auto_backup_drive_status", "Dinonaktifkan oleh pengguna")
                                    .putLong("last_auto_backup_drive_time", now)
                                    .apply()
                                driveStatus = "Dinonaktifkan"
                            } else {
                                securityPrefs.edit()
                                    .putString("last_auto_backup_drive_status", "Tidak Aktif (Google Drive belum terhubung)")
                                    .putLong("last_auto_backup_drive_time", 0L)
                                    .apply()
                                driveStatus = "Tidak Aktif (Belum Terhubung)"
                            }
                        }
                        if (driveStatus == "Berhasil") {
                            showSuccessNotification(context, backupFile.name, driveStatus)
                        } else if (driveStatus == "Gagal") {
                            failed = true
                            showFailureNotification(context)
                        }
                    } finally {
                        // Cadangan lokal sudah tidak dipakai; jangan tumpuk di perangkat.
                        if (backupFile.exists()) backupFile.delete()
                    }
                }
                is BackupHelper.BackupResult.Error -> {
                    failed = true
                    SecureLog.e("BackupWorker", "Pencadangan otomatis gagal: ${result.message}")
                    securityPrefs.edit()
                        .putString("last_auto_backup_local_status", "Gagal")
                        .putLong("last_auto_backup_local_time", now)
                        .apply()
                    showFailureNotification(context)
                    if (runAttemptCount < 3) {
                        shouldRetry = true
                    }
                }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            failed = true
            SecureLog.e("BackupWorker", "Gagal melakukan pencadangan otomatis", e)
            securityPrefs.edit()
                .putString("last_auto_backup_local_status", "Gagal")
                .putLong("last_auto_backup_local_time", now)
                .apply()
            showFailureNotification(context)
            if (runAttemptCount < 3) {
                shouldRetry = true
            }
        }
        return if (shouldRetry) {
            SecureLog.d("BackupWorker", "Menjadwalkan ulang pencadangan otomatis via WorkManager retry")
            Result.retry()
        } else if (failed) {
            Result.failure()
        } else {
            Result.success()
        }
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
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntentFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getActivity(context, 1002, clickIntent, pendingIntentFlags)

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(com.example.R.drawable.ic_catbit_status)
            .setContentTitle("Pencadangan Otomatis Gagal ⚠️")
            .setContentText("Cadangan ke Google Drive gagal. Ketuk untuk membuka aplikasi dan mencadangkan secara manual.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("Pencadangan otomatis ke Google Drive gagal dilakukan. Silakan ketuk untuk membuka aplikasi dan mencoba melakukan pencadangan secara manual agar data Anda tetap aman."))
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
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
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
