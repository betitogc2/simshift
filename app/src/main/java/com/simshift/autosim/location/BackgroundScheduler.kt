package com.simshift.autosim.location

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.simshift.autosim.domain.SimShiftConfig

/**
 * Silent AlarmManager scheduler replacing the persistent Foreground Service.
 * Works alongside hardware GeofencingClient with ZERO persistent notifications.
 */
object BackgroundScheduler {

    private const val ALARM_REQ_CODE = 6201

    private fun buildPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, PeriodicCheckReceiver::class.java)
        return PendingIntent.getBroadcast(
            context,
            ALARM_REQ_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun scheduleNext(
        context: Context,
        config: SimShiftConfig,
        fastDebouncePoll: Boolean = false
    ) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = buildPendingIntent(context)
        if (!config.masterEnabled || !config.hasAnyConfiguredTrigger()) {
            am.cancel(pi)
            return
        }
        val delayMs = if (fastDebouncePoll) {
            20_000L
        } else {
            config.periodicCheckMinutes.coerceIn(1, 30) * 60_000L
        }
        val triggerAt = SystemClock.elapsedRealtime() + delayMs
        runCatching {
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
        }
    }

    fun cancel(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        runCatching { am.cancel(buildPendingIntent(context)) }
    }
}
