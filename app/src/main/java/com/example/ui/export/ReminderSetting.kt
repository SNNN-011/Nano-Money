package com.example.ui.export

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.*
import com.example.ui.components.*
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import com.example.util.NotificationScheduler

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReminderSetting() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("reminder_prefs", 0) }
    var enabled by remember { mutableStateOf(prefs.getBoolean("reminder_enabled", false)) }
    var denied by rememberSaveable { mutableStateOf(false) }
    var hour by rememberSaveable { mutableIntStateOf(prefs.getInt("reminder_hour", 20)) }
    var minute by rememberSaveable { mutableIntStateOf(prefs.getInt("reminder_minute", 0)) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val label = "%02d.%02d".format(java.util.Locale.ROOT, hour, minute)
    fun apply(value: Boolean) {
        enabled = value
        NotificationScheduler.scheduleDailyReminder(context, value, hour, minute)
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        if (granted) { picking = true }
    }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var allowed by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit, lifecycleOwner = owner) {
        allowed = NotificationManagerCompat.from(context).areNotificationsEnabled()
        onPauseOrDispose {}
    }
    ActionRow("Pengingat", if (enabled && allowed) "Sekitar pukul $label · Ketuk untuk mematikan"
        else "Nonaktif · Pilih jam pengingat", Icons.Outlined.Notifications) {
        when {
            allowed -> if (enabled) apply(false) else picking = true
            Build.VERSION.SDK_INT >= 33 && !denied -> request.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            else -> denied = true
        }
    }
    if (enabled && allowed) TextButton({ picking = true }) { Text("Ubah jam pengingat") }
    if (picking) {
        val clock = rememberTimePickerState(hour, minute, is24Hour = true)
        EditorialDialog({ picking = false }) {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                SheetTitle("Jam pengingat") { picking = false }
                TimeInput(clock)
                EditorialButton("Simpan jam", {
                    hour = clock.hour
                    minute = clock.minute
                    picking = false
                    allowed = NotificationManagerCompat.from(context).areNotificationsEnabled()
                    if (allowed) apply(true) else denied = true
                }, Modifier.fillMaxWidth())
            }
        }
    }
    if (denied && !allowed) TextButton({
        context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    }) { Text("Izinkan notifikasi di pengaturan HP") }
}
