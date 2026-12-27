package com.simshift.autosim.location

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.simshift.autosim.SimShiftApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class PeriodicCheckReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = SimShiftApp.instance
        val config = app.repository.config.value
        if (!config.masterEnabled || !config.hasAnyConfiguredTrigger()) {
            BackgroundScheduler.cancel(context)
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val anyNearbyWifi = config.zones.any { it.enabled && it.wifiTriggerEnabled && it.wifiMatchNearby }
                if (anyNearbyWifi) {
                    app.wifiInspector.requestScan()
                    delay(1200L)
                }

                val anyGeofence = config.zones.any { it.enabled && it.geofenceEnabled && it.hasCoordinates }
                val isPendingDebounce = app.runtimeState.state.value.pendingTargetSubId > 0

                app.evaluateAndSwitchIfNeeded(
                    triggerSource = if (isPendingDebounce) "Confirmación anti-rebote" else "Verificación silenciosa",
                    fetchFreshGps = anyGeofence,
                    bypassDebounce = false
                )
            } finally {
                val latestConfig = app.repository.config.value
                val stillPending = app.runtimeState.state.value.pendingTargetSubId > 0
                BackgroundScheduler.scheduleNext(context, latestConfig, fastDebouncePoll = stillPending)
                pendingResult.finish()
            }
        }
    }
}
