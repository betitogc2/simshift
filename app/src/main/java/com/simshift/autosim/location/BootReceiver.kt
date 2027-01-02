package com.simshift.autosim.location

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.simshift.autosim.SimShiftApp

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            SimShiftApp.instance.syncAutomationServices()
        }
    }
}
