package com.apivance.monitor.analytics

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.apivance.monitor.MainActivity
import com.apivance.monitor.R

/**
 * Notificaciones del sistema para alertas críticas nuevas mientras la app está en ejecución.
 * Evita repeticiones: la misma alerta no se vuelve a notificar antes de 30 minutos.
 */
class AlertNotifier(private val context: Context) {
    private val lastNotified = HashMap<String, Long>()
    private val cooldownMs = 30 * 60_000L

    init {
        val channel = NotificationChannel(CHANNEL, "Alertas de la colmena", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Valores fuera de los límites configurados y pérdida de datos del ESP32-S3"
        }
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    fun canNotify(): Boolean = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun notify(alerts: List<LiveAlert>) {
        if (!canNotify()) return
        val now = SystemClock.elapsedRealtime()
        alerts.filter { it.severity == AlertSeverity.CRITICAL }.forEach { alert ->
            val last = lastNotified[alert.key]
            if (last != null && now - last < cooldownMs) return@forEach
            lastNotified[alert.key] = now
            val intent = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val notification = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_shield_check)
                .setContentTitle(alert.title)
                .setContentText(alert.detail)
                .setStyle(NotificationCompat.BigTextStyle().bigText(alert.detail))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(intent)
                .setAutoCancel(true)
                .build()
            try {
                NotificationManagerCompat.from(context).notify(alert.key.hashCode(), notification)
            } catch (_: SecurityException) { }
        }
        // Al resolverse una alerta se permite volver a notificarla si reaparece.
        val active = alerts.map { it.key }.toSet()
        lastNotified.keys.retainAll { it in active || now - (lastNotified[it] ?: 0) < cooldownMs }
    }

    private companion object { const val CHANNEL = "hive_alerts" }
}
