package com.aprovecha.app.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteException
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.aprovecha.app.AprovechaApplication
import com.aprovecha.app.MainActivity
import com.aprovecha.app.R
import com.aprovecha.app.data.HOME_KITCHEN
import com.aprovecha.app.domain.KitchenAgenda
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.concurrent.TimeUnit

internal const val OPEN_KITCHEN_AGENDA = "com.aprovecha.app.OPEN_KITCHEN_AGENDA"

class ExpiryReminders internal constructor(private val context: Context) {
    private val preferences = context.getSharedPreferences("expiry_reminders", Context.MODE_PRIVATE)
    private val notifications = NotificationManagerCompat.from(context)
    private val optedIn = MutableStateFlow(preferences.getBoolean(ENABLED, false))
    val enabled = optedIn.asStateFlow()

    fun canNotify(): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) return false
        return notifications.areNotificationsEnabled() &&
            notifications.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun setEnabled(value: Boolean) {
        preferences.edit { putBoolean(ENABLED, value) }
        optedIn.value = value
        val work = WorkManager.getInstance(context)
        if (value) {
            ensureScheduled()
            work.enqueueUniqueWork(INITIAL, ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<ExpiryReminderWorker>().build())
        } else {
            work.cancelUniqueWork(PERIODIC)
            work.cancelUniqueWork(INITIAL)
            clearNotification()
        }
    }

    internal fun ensureScheduled() {
        if (!enabled.value) return
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Fechas de alimentos",
            NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Recordatorios de caducidad y consumo preferente para tu cocina."
        })
        val daily = PeriodicWorkRequestBuilder<ExpiryReminderWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(1, TimeUnit.DAYS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, daily)
    }

    internal fun clearNotification() = notifications.cancel(NOTIFICATION_ID)

    internal fun deliver(agenda: KitchenAgenda) {
        if (!enabled.value || !canNotify()) return
        val count = agenda.dueForReminder.size
        if (count == 0) {
            clearNotification()
            return
        }
        val date = agenda.today.toString()
        if (preferences.getString(LAST_DATE, null) == date) return
        val open = Intent(context, MainActivity::class.java)
            .putExtra(OPEN_KITCHEN_AGENDA, true)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val tap = PendingIntent.getActivity(context, NOTIFICATION_ID, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val message = if (count == 1) "Un lote tiene fecha de etiqueta hoy o en los próximos 3 días."
            else "$count lotes tienen fecha de etiqueta hoy o en los próximos 3 días."
        val summary = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_market_mono)
            .setContentTitle("Revisa tu agenda de cocina")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
        try {
            notifications.notify(NOTIFICATION_ID, summary)
            preferences.edit { putString(LAST_DATE, date) }
        } catch (_: SecurityException) {
            // El sistema puede cambiar el permiso entre la consulta y el aviso.
        }
    }

    private companion object {
        const val ENABLED = "enabled"
        const val LAST_DATE = "last_date"
        const val CHANNEL = "expiry"
        const val INITIAL = "expiry_initial"
        const val PERIODIC = "expiry_daily"
        const val NOTIFICATION_ID = 22
    }
}

class ExpiryReminderWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val app = applicationContext as AprovechaApplication
        val reminders = app.expiryReminders
        if (!reminders.enabled.value || !reminders.canNotify()) return Result.success()
        return try {
            val repository = app.repository
            if (repository.activeKitchen.first() == HOME_KITCHEN) {
                val lots = repository.lots(HOME_KITCHEN).first()
                if (repository.activeKitchen.first() == HOME_KITCHEN) withContext(Dispatchers.Main.immediate) {
                    reminders.deliver(KitchenAgenda(lots, LocalDate.now()))
                }
            }
            Result.success()
        } catch (_: SQLiteException) {
            Result.retry()
        }
    }
}
