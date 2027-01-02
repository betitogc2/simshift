package com.simshift.autosim.location

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.simshift.autosim.MainActivity
import com.simshift.autosim.R
import com.simshift.autosim.domain.SimSlotInfo
import com.simshift.autosim.switcher.SimSettingsOpener

/**
 * Clean, switch-only notifications:
 * - Zero persistent foreground notifications.
 * - Notifies ONLY when the active mobile data SIM actually changes (plus optional 1-tap fallback if Shizuku fails).
 */
object SimShiftNotifications {

    const val CHANNEL_MONITOR_LEGACY = "simshift_monitor"
    const val CHANNEL_SWITCHES = "simshift_switches"
    const val CHANNEL_ALERTS = "simshift_alerts"
    const val CHANNEL_APP_MONITOR = "simshift_app_monitor"

    const val NOTIF_ID_MONITOR_LEGACY = 1001
    const val NOTIF_ID_SWITCH_RESULT = 1002
    const val NOTIF_ID_MANUAL_ACTION = 1003
    const val NOTIF_ID_SHIZUKU_STOPPED = 1004
    const val NOTIF_ID_APP_MONITOR = 1005

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        // Clean up any leftover persistent monitor notification/channel from v1.1.x
        runCatching { nm.cancel(NOTIF_ID_MONITOR_LEGACY) }
        runCatching { nm.deleteNotificationChannel(CHANNEL_MONITOR_LEGACY) }

        val switchChannel = NotificationChannel(
            CHANNEL_SWITCHES,
            "Cambios de red móvil",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Avisa únicamente cuando cambia la SIM de datos móviles."
        }

        val alertChannel = NotificationChannel(
            CHANNEL_ALERTS,
            "Acción rápida de SIM",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Avisos opcionales si Shizuku no pudo aplicar un cambio automático."
        }

        val appMonitorChannel = NotificationChannel(
            CHANNEL_APP_MONITOR,
            "Detector por aplicación (silencioso)",
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = "Solo aparece cuando tienes reglas por app activas (puedes ocultarlo aquí)."
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }

        nm.createNotificationChannel(switchChannel)
        nm.createNotificationChannel(alertChannel)
        nm.createNotificationChannel(appMonitorChannel)
    }

    fun buildAppMonitorNotification(
        context: Context,
        activeRulesCount: Int,
        currentAppLabel: String?
    ): android.app.Notification {
        ensureChannels(context)
        val openAppIntent = PendingIntent.getActivity(
            context,
            10,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val disablePending = PendingIntent.getBroadcast(
            context,
            11,
            Intent(context, NotificationActionReceiver::class.java)
                .setAction(NotificationActionReceiver.ACTION_DISABLE_MASTER),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = if (!currentAppLabel.isNullOrBlank()) {
            "Regla activa: $currentAppLabel"
        } else {
            "Vigilando $activeRulesCount app(s) con pantalla encendida"
        }
        return NotificationCompat.Builder(context, CHANNEL_APP_MONITOR)
            .setSmallIcon(R.drawable.ic_simshift_notif)
            .setContentTitle("SimShift • Reglas por app")
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(openAppIntent)
            .addAction(0, "Desactivar", disablePending)
            .build()
    }

    fun showSwitchSuccessNotification(
        context: Context,
        toSim: SimSlotInfo,
        contextLabel: String,
        reason: String
    ) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)
        val openAppIntent = PendingIntent.getActivity(
            context,
            1,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = "Red móvil → ${toSim.shortTitle}"
        val body = reason.ifBlank { contextLabel }

        val notif = NotificationCompat.Builder(context, CHANNEL_SWITCHES)
            .setSmallIcon(R.drawable.ic_simshift_notif)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setContentIntent(openAppIntent)
            .build()

        NotificationManagerCompat.from(context).notify(NOTIF_ID_SWITCH_RESULT, notif)
    }

    fun showManualActionNotification(
        context: Context,
        toSim: SimSlotInfo,
        contextLabel: String,
        reason: String
    ) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)

        val openSimPending = PendingIntent.getActivity(
            context,
            3,
            SimSettingsOpener.buildSimManagerIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val retryPending = PendingIntent.getBroadcast(
            context,
            4,
            Intent(context, NotificationActionReceiver::class.java)
                .setAction(NotificationActionReceiver.ACTION_RETRY_SWITCH)
                .putExtra(NotificationActionReceiver.EXTRA_TARGET_SUB_ID, toSim.subscriptionId)
                .putExtra(NotificationActionReceiver.EXTRA_CONTEXT_LABEL, contextLabel),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val body = "$contextLabel: cambia datos a ${toSim.shortTitle}. ($reason)"

        val notif = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_simshift_notif)
            .setContentTitle("Cambiar red → ${toSim.shortTitle}")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(openSimPending)
            .addAction(0, "Abrir Admin. SIM", openSimPending)
            .addAction(0, "Reintentar", retryPending)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        NotificationManagerCompat.from(context).notify(NOTIF_ID_MANUAL_ACTION, notif)
    }

    fun showShizukuStoppedAlert(context: Context) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)

        val openAppIntent = PendingIntent.getActivity(
            context,
            5,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_simshift_notif)
            .setContentTitle("Shizuku está detenido")
            .setContentText("Abre Shizuku-Next para reactivar el cambio automático de red.")
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        NotificationManagerCompat.from(context).notify(NOTIF_ID_SHIZUKU_STOPPED, notif)
    }

    fun canPostNotifications(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }
}
