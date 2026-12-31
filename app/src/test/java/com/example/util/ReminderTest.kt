package com.example.util

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.receiver.ReminderReceiver
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReminderTest {
    @Test fun rebootReschedulesOnceAndDisabledReminderStaysSilent() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java)!!)
        val notifications = shadowOf(app.getSystemService(NotificationManager::class.java)!!)
        val receiver = ReminderReceiver()
        val before = alarms.scheduledAlarms.size
        NotificationScheduler.scheduleDailyReminder(app, true, 20, 15)
        receiver.onReceive(app, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(before + 1, alarms.scheduledAlarms.size)
        assertNull(notifications.getNotification(1003))
        receiver.onReceive(app, Intent())
        val reminder = requireNotNull(notifications.getNotification(1003))
        assertEquals("com.example.CATAT", shadowOf(reminder.contentIntent).savedIntent.action)
        assertEquals(before + 1, alarms.scheduledAlarms.size)
        app.getSystemService(NotificationManager::class.java)!!.cancel(1003)
        NotificationScheduler.scheduleDailyReminder(app, false, 20, 15)
        receiver.onReceive(app, Intent())
        assertNull(notifications.getNotification(1003))
        assertEquals(before, alarms.scheduledAlarms.size)
    }
}
