package com.example.ui.export

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.material3.*
import com.example.ui.components.ActionRowIcon
import com.example.ui.theme.Ink
import com.example.ui.theme.InkMuted
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.ui.components.EditorialButton
import com.example.ui.components.EditorialButtonStyle
import com.example.util.NotificationScheduler
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReminderSetting() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("reminder_prefs", 0) }
    val notifications = remember(context) { NotificationManagerCompat.from(context) }
    var enabled by remember { mutableStateOf(prefs.getBoolean("reminder_enabled", false)) }
    var allowed by remember { mutableStateOf(notifications.areNotificationsEnabled()) }
    var denied by rememberSaveable { mutableStateOf(false) }
    var hour by rememberSaveable { mutableIntStateOf(prefs.getInt("reminder_hour",20)) }
    var minute by rememberSaveable { mutableIntStateOf(prefs.getInt("reminder_minute",0)) }
    var editing by rememberSaveable { mutableStateOf(false) }
    fun setReminder(value: Boolean) {
        NotificationScheduler.scheduleDailyReminder(context,value,hour,minute)
        enabled=value
        editing=false
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = granted
        denied = !granted
        if (granted) setReminder(true)
    }
    LifecycleResumeEffect(Unit) {
        allowed = notifications.areNotificationsEnabled()
        onPauseOrDispose {}
    }

    fun toggle(value:Boolean) {
        allowed=notifications.areNotificationsEnabled()
        when {
            !value || allowed -> setReminder(value)
            Build.VERSION.SDK_INT >= 33 && !denied -> request.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            else -> denied=true
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal=12.dp), verticalAlignment=Alignment.CenterVertically) {
        Row(Modifier.weight(1f).heightIn(min=64.dp).clickable { editing=!editing }.testTag("reminder_time"),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            ActionRowIcon(Icons.Outlined.Notifications)
            Column {
                Text("Pengingat",color=Ink,style=MaterialTheme.typography.labelLarge)
                Text(String.format(Locale.ROOT,"Setiap hari · %02d.%02d",hour,minute),color=InkMuted,style=MaterialTheme.typography.bodySmall)
            }
        }
        SimpanSwitch(enabled && allowed,Modifier.testTag("reminder_switch")
            .toggleable(enabled && allowed,role=Role.Switch,onValueChange=::toggle))
    }
    androidx.compose.animation.AnimatedVisibility(visible=editing) {
        val clock=rememberTimePickerState(hour,minute,is24Hour=true)
        Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally) {
            TimeInput(clock)
            Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(8.dp)){
                EditorialButton("Batal",{editing=false},Modifier.weight(1f),style=EditorialButtonStyle.Ghost)
                EditorialButton(if(enabled && allowed)"Simpan" else "Aktifkan",{
                    hour=clock.hour;minute=clock.minute;toggle(true)
                },Modifier.weight(1f),testTag="reminder_save")
            }
        }
    }
    if (!allowed && (denied || enabled)) {
        EditorialButton("Izinkan notifikasi", {
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }, Modifier.fillMaxWidth(), style = EditorialButtonStyle.Ghost)
    }
}
