package com.aprovecha.app.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aprovecha.app.R
import com.aprovecha.app.notifications.ExpiryReminders

@Composable
internal fun ReminderSettings(reminders: ExpiryReminders) {
    val context = LocalContext.current
    val enabled by reminders.enabled.collectAsStateWithLifecycle()
    var allowed by remember { mutableStateOf(reminders.canNotify()) }
    var denied by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = reminders.canNotify()
        denied = !granted || !allowed
        if (!denied) reminders.setEnabled(true)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { allowed = reminders.canNotify() }
    Page {
        Title("Recordatorios")
        Surface(color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(R.drawable.ic_bell)
                    Text("Fechas de alimentos", style = MaterialTheme.typography.titleLarge)
                }
                Text("Recibe un aviso sobre los lotes con fecha de hoy o de los próximos tres días.")
            }
        }
        if (enabled) {
            Text(if (allowed) "Avisos activos" else "Android bloquea los avisos.",
                style = MaterialTheme.typography.titleMedium)
            Secondary("Desactivar recordatorios") { reminders.setEnabled(false) }
        } else {
            Primary("Activar recordatorios") {
                if (reminders.canNotify()) {
                    allowed = true
                    denied = false
                    reminders.setEnabled(true)
                } else if (Build.VERSION.SDK_INT >= 33) {
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    denied = true
                }
            }
        }
        if (!allowed && (enabled || denied)) {
            Secondary("Abrir ajustes de notificaciones") {
                context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }
        }
        Text("Hasta un aviso por día. Android decide la hora de entrega.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}
