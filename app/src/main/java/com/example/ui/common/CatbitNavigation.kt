package com.example.ui.common

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.outlined.Person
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.shadow
import com.example.ui.onboarding.OnboardingAnchor

@Composable
internal fun CatbitNavigation(route: String, go: (TrackerTab) -> Unit, add: () -> Unit,
    home: OnboardingAnchor, chat: OnboardingAnchor, plus: OnboardingAnchor,
    calendar: OnboardingAnchor, report: OnboardingAnchor) {
    Column(Modifier.background(if (route == TrackerTab.CHAT.name) Cream.copy(alpha=.55f) else Cream).testTag("app_navigation_bar")) {
        HairlineDivider()
        Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            @Composable
            fun RowScope.destination(tab: TrackerTab, label: String, icon: ImageVector, tag: String, anchor: OnboardingAnchor) {
                val current = tab.name == route
                val tint = if (current) readableInk(Cream, ActionFill) else InkMuted
                Column(Modifier.weight(1f).heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp))
                    .semantics { selected = current }.clickable(role = Role.Tab) { go(tab) }
                    .testTag(tag).then(anchor.modifier()),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(icon, null, Modifier.size(23.dp), tint = tint)
                    Text(label, color = tint, fontSize = 11.sp, lineHeight = 15.sp, textAlign = TextAlign.Center,
                        fontWeight = if (current) FontWeight.Bold else FontWeight.Normal)
                }
            }
            destination(TrackerTab.BERANDA, "Beranda", Icons.Outlined.Home, "nav_beranda", home)
            destination(TrackerTab.CHAT, "Chat", Icons.Outlined.ChatBubbleOutline, "nav_chat", chat)
            IconButton(add, Modifier.size(52.dp).testTag("nav_transaksi_baru").then(plus.modifier())
                .shadow(4.dp, RoundedCornerShape(20.dp), spotColor = Orange).background(Mango, RoundedCornerShape(20.dp))) {
                Icon(Icons.Outlined.Add, "Catat", Modifier.size(30.dp), tint = Cocoa)
            }
            destination(TrackerTab.KALENDER, "Kalender", Icons.Outlined.DateRange, "nav_kalender", calendar)
            destination(TrackerTab.AKUN, "Akun", androidx.compose.material.icons.Icons.Outlined.Person, "nav_akun", report)
        }
    }
}
