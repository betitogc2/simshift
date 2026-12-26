package com.simshift.autosim.location

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.simshift.autosim.SimShiftApp
import com.simshift.autosim.domain.ShizukuStatus
import com.simshift.autosim.switcher.ShizukuSimSwitcher

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            val app = SimShiftApp.instance
            val config = app.repository.config.value
            if (config.masterEnabled) {
                app.geofenceManager.syncGeofence(config)
                SimShiftMonitorService.start(context)
                if (config.notifyIfShizukuStopped &&
                    ShizukuSimSwitcher.getStatus(context) == ShizukuStatus.NOT_RUNNING
                ) {
                    SimShiftNotifications.showShizukuStoppedAlert(context)
                }
            }
        }
    }
}
