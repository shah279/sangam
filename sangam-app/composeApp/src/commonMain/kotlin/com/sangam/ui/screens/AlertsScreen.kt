package com.sangam.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sangam.alerts.AlertKind
import com.sangam.alerts.AlertSettings
import com.sangam.alerts.PastAlert
import com.sangam.ui.Navigator
import com.sangam.ui.components.*
import com.sangam.ui.theme.SangamTheme
import com.sangam.util.timeOrDay

@Composable
fun AlertsScreen(nav: Navigator, alerts: AlertSettings) {
    val c = SangamTheme.colors
    Column(Modifier.fillMaxSize()) {
        BackHeader("", nav::back)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(pushedListPadding())) {
            Column(Modifier.padding(start = Gutter, end = Gutter, top = 6.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Alerts", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                Text("A notification on this phone when something needs your attention.", style = MaterialTheme.typography.bodyLarge, color = c.muted)
            }
            if (alerts.blocked) Blocked(alerts::openSystemSettings)
            AlertKind.entries.forEach { kind -> KindRow(kind, kind in alerts.on) { alerts.set(if (it) alerts.on + kind else alerts.on - kind) } }
            HorizontalDivider(Modifier.padding(horizontal = Gutter))
            Column(Modifier.padding(horizontal = Gutter, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (alerts.on.isEmpty()) PrimaryButton("Turn on all alerts", Modifier.fillMaxWidth()) { alerts.set(AlertKind.entries.toSet()) }
                else if (!alerts.blocked) OutlinedButton(alerts::sendTest, Modifier.fillMaxWidth().heightIn(min = 52.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = c.ink)) {
                    Text("Send a test alert", style = MaterialTheme.typography.labelLarge)
                }
                Text(
                    "Sangam checks about once an hour from 8 am to 10 pm. If alerts come late, set its battery use to Unrestricted in your phone's settings.",
                    style = MaterialTheme.typography.bodySmall, color = c.muted,
                )
            }
            if (alerts.recent.isNotEmpty()) SectionTitle("Recent alerts", Modifier.padding(start = Gutter, end = Gutter, top = 8.dp, bottom = 10.dp))
            alerts.recent.forEach { PastAlertRow(it) { it.link.toScreen()?.let(nav::openFrom) } }
        }
    }
}

@Composable
private fun PastAlertRow(alert: PastAlert, onClick: () -> Unit) = ListRow(onClick) {
    val muted = SangamTheme.colors.muted
    Column(Modifier.weight(1f)) {
        Text(alert.title, style = MaterialTheme.typography.titleMedium)
        Text(alert.text, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
    Text(timeOrDay(alert.at), style = MaterialTheme.typography.bodySmall, color = muted)
}

@Composable
private fun KindRow(kind: AlertKind, on: Boolean, onChange: (Boolean) -> Unit) {
    Column(Modifier.toggleable(on, role = Role.Switch, onValueChange = onChange).padding(horizontal = Gutter)) {
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(kind.title, style = MaterialTheme.typography.titleMedium)
                Text(kind.detail, style = MaterialTheme.typography.bodySmall, color = SangamTheme.colors.muted)
            }
            Switch(on, onCheckedChange = null)
        }
    }
}

@Composable
private fun Blocked(onFix: () -> Unit) {
    Surface(Modifier.fillMaxWidth().padding(start = Gutter, end = Gutter, bottom = 18.dp), shape = MaterialTheme.shapes.large, color = SangamTheme.colors.surface) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Your phone is blocking notifications from Sangam, so no alerts can appear.", style = MaterialTheme.typography.bodyLarge)
            PrimaryButton("Open phone settings", onClick = onFix)
        }
    }
}
