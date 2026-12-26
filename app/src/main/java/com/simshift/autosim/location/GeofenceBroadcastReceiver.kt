package com.simshift.autosim.location

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.simshift.autosim.SimShiftApp
import com.simshift.autosim.domain.LocationSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class GeofenceBroadcastReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) return

        val transition = event.geofenceTransition
        val hintInside: Boolean? = when (transition) {
            Geofence.GEOFENCE_TRANSITION_ENTER,
            Geofence.GEOFENCE_TRANSITION_DWELL -> true
            Geofence.GEOFENCE_TRANSITION_EXIT -> false
            else -> null
        } ?: return

        val triggeredZoneId = event.triggeringGeofences
            ?.firstOrNull()
            ?.requestId
            ?.let { GeofenceManager.zoneIdFromRequestId(it) }

        val app = SimShiftApp.instance
        val zoneName = app.repository.config.value.zones
            .firstOrNull { it.id == triggeredZoneId }
            ?.name
            ?: "zona"

        val triggerLabel = when (transition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> "Geocerca: entrada a $zoneName"
            Geofence.GEOFENCE_TRANSITION_DWELL -> "Geocerca: permanencia en $zoneName"
            Geofence.GEOFENCE_TRANSITION_EXIT -> "Geocerca: salida de $zoneName"
            else -> "Geocerca ($zoneName)"
        }

        val triggeringLoc = event.triggeringLocation?.let {
            LocationSnapshot(
                latitude = it.latitude,
                longitude = it.longitude,
                accuracyMeters = it.accuracy,
                timestampMs = if (it.time > 0L) it.time else System.currentTimeMillis()
            )
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.evaluateAndSwitchIfNeeded(
                    triggerSource = triggerLabel,
                    overrideLocation = triggeringLoc,
                    geofenceHintZoneId = triggeredZoneId,
                    geofenceHintInside = hintInside,
                    bypassDebounce = transition == Geofence.GEOFENCE_TRANSITION_DWELL
                )
            } finally {
                pendingResult.finish()
            }
        }
    }
}
