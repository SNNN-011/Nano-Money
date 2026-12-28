package com.example.util

import android.content.Context
import com.example.util.SecureLog
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.worker.BackupWorker
import java.util.Calendar
import java.util.concurrent.TimeUnit

object BackupScheduler {
    private const val UNIQUE_WORK_NAME = "AutoBackupWork"

    fun schedulePeriodicBackup(
        context: Context, 
        enabled: Boolean, 
        interval: String, 
        hour: Int = 2, 
        minute: Int = 0, 
        dayOfWeek: Int = Calendar.SUNDAY,
        forceUpdate: Boolean = false
    ) {
        val workManager = WorkManager.getInstance(context)

        if (!enabled) {
            workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
            SecureLog.d("BackupScheduler", "Pencadangan otomatis dinonaktifkan")
            return
        }

        val owner = GoogleDriveHelper.getConnectedDriveAccount(context)?.id ?: return
        val calendar = Calendar.getInstance().apply {
            timeInMillis = System.currentTimeMillis()
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)

            if (interval == "weekly") {
                set(Calendar.DAY_OF_WEEK, dayOfWeek)
                // Jika jam atau hari tersebut sudah terlewat, jadwalkan untuk minggu esok
                if (timeInMillis <= System.currentTimeMillis()) {
                    add(Calendar.WEEK_OF_YEAR, 1)
                }
            } else {
                // Jika jam tersebut sudah terlewat hari ini, jadwalkan untuk hari esok
                if (timeInMillis <= System.currentTimeMillis()) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }
        }
        val initialDelay = calendar.timeInMillis - System.currentTimeMillis()

        val repeatInterval = if (interval == "weekly") 7L else 1L

        val constraints = androidx.work.Constraints.Builder()
            .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()

        val periodicWorkRequest = PeriodicWorkRequestBuilder<BackupWorker>(
            repeatInterval, TimeUnit.DAYS
        )
            .setInputData(androidx.work.workDataOf("owner" to owner))
            .setConstraints(constraints)
            .setInitialDelay(initialDelay, TimeUnit.MILLISECONDS)
            .setBackoffCriteria(
                androidx.work.BackoffPolicy.EXPONENTIAL,
                androidx.work.WorkRequest.MIN_BACKOFF_MILLIS,
                TimeUnit.MILLISECONDS
            )
            .addTag(UNIQUE_WORK_NAME)
            .build()

        val policy = if (forceUpdate) ExistingPeriodicWorkPolicy.REPLACE else ExistingPeriodicWorkPolicy.KEEP

        try {
            workManager.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                policy,
                periodicWorkRequest
            )
            SecureLog.d(
                "BackupScheduler", 
                "Pencadangan otomatis diatur menggunakan WorkManager (${policy.name}): $interval mulai pukul ${String.format(java.util.Locale.ROOT, "%02d:%02d", hour, minute)} (Initial delay: ${TimeUnit.MILLISECONDS.toMinutes(initialDelay)} menit)"
            )
        } catch (e: Exception) {
            SecureLog.e("BackupScheduler", "Gagal mengatur WorkManager untuk pencadangan otomatis: ${e.message}", e)
        }
    }
}
