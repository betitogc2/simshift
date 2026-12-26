package com.simshift.autosim.location

import android.Manifest
import android.app.Notification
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
import com.simshift.autosim.domain.TargetContext
import com.simshift.autosim.switcher.SimSettingsOpener

object SimShiftNotifications {

    const val CHANNEL_MONITOR = "simshift_monitor"
    const val CHANNEL_SWITCHES = "simshift_switches"
    const val CHANNEL_ALERTS = "simshift_alerts"

    const val NOTIF_ID_MONITOR = 1001
    const val NOTIF_ID_SWITCH_RESULT = 1002
    const val NOTIF_ID_MANUAL_ACTION = 1003
    const val NOTIF_ID_SHIZUKU_STOPPED = 1004
    const val NOTIF_ID_PENDING_UNLOCK = 1005

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val monitorChannel = NotificationChannel(
            CHANNEL_MONITOR,
            "Monitoreo de zona activo",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Muestra en silencio tu zona actual y la SIM de datos activa."
            setShowBadge(false)
        }

        val switchChannel = NotificationChannel(
            CHANNEL_SWITCHES,
            "Cambios automáticos de SIM",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Confirma cuando SimShift cambia entre tu SIM física y tu eSIM."
        }

        val alertChannel = NotificationChannel(
            CHANNEL_ALERTS,
            "Avisos y acciones rápidas",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Avisos cuando Shizuku se detiene al reiniciar o se requiere acción rápida."
        }

        nm.createNotificationChannel(monitorChannel)
        nm.createNotificationChannel(switchChannel)
        nm.createNotificationChannel(alertChannel)
    }

    fun buildMonitorNotification(
        context: Context,
        title: String,
        subtitle: String
    ): Notification {
        ensureChannels(context)
        val openAppIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val checkNowIntent = PendingIntent.getBroadcast(
            context,
            10,
            Intent(context, NotificationActionReceiver::class.java)
                .setAction(NotificationActionReceiver.ACTION_EVALUATE_NOW),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_MONITOR)
            .setSmallIcon(R.drawable.ic_simshift_notif)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openAppIntent)
            .addAction(0, "Verificar ahora", checkNowIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    fun showSwitchSuccessNotification(
        context: Context,
        toSim: SimSlotInfo,
        targetContext: TargetContext,
        triggerSource: String,
        engineUsed: String
    ) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)
        val openAppIntent = PendingIntent.getActivity(
            context,
            1,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = "Datos móviles → ${toSim.shortTitle}"
        val body = "${targetContext.label} • $triggerSource (vía $engineUsed)"

        val notif = NotificationCompat.Builder(context, CHANNEL_SWITCHES)
            .setSmallIcon(R.drawable.ic_simshift_notif)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)
            .build()

        NotificationManagerCompat.from(context).notify(NOTIF_ID_SWITCH_RESULT, notif)
    }

    fun showPendingUnlockNotification(
        context: Context,
        toSim: SimSlotInfo,
        targetContext: TargetContext
    ) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)
        val openSimIntent = PendingIntent.getActivity(
            context,
            2,
            SimSettingsOpener.buildSimManagerIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_simshift_notif)
            .setContentTitle("Desbloquea para cambiar a ${toSim.compactLabel}")
            .setContentText("${targetContext.label}: Accesibilidad aplicará el cambio en cuanto desbloquees.")
            .setAutoCancel(true)
            .setContentIntent(openSimIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

        NotificationManagerCompat.from(context).notify(NOTIF_ID_PENDING_UNLOCK, notif)
    }

    fun showManualActionNotification(
        context: Context,
        toSim: SimSlotInfo,
        targetContext: TargetContext,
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
                .putExtra(NotificationActionReceiver.EXTRA_TARGET_CONTEXT, targetContext.name),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val body = "${targetContext.label}: cambia datos a ${toSim.shortTitle}. ($reason)"

        val notif = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_simshift_notif)
            .setContentTitle("Cambiar datos → ${toSim.shortTitle}")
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
            .setContentText("Si reiniciaste el Samsung, inicia Shizuku vía Depuración inalámbrica para mantener cambios silenciosos.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "Si reiniciaste tu Samsung, abre Shizuku y pulsa «Iniciar vía depuración inalámbrica» para reactivar el cambio silencioso con pantalla apagada."
                )
            )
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
