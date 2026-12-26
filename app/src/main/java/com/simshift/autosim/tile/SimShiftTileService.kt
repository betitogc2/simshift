package com.simshift.autosim.tile

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.simshift.autosim.SimShiftApp
import com.simshift.autosim.domain.ManualOverrideMode
import com.simshift.autosim.domain.TargetContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Samsung Quick Settings Tile for instant 1-tap Data SIM switching.
 * Displays the active data SIM name & type (SIM física / eSIM) and toggles between
 * Work SIM and Personal eSIM, setting a 2-hour manual override so Geofence doesn't revert it.
 */
class SimShiftTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTileVisuals()
    }

    override fun onClick() {
        super.onClick()
        val app = SimShiftApp.instance
        val config = app.repository.config.value
        val sims = app.simInspector.getActiveSims()
        val currentSubId = app.simInspector.getDefaultDataSubId()

        val targetSubId: Int
        val targetContext: TargetContext
        val overrideMode: ManualOverrideMode

        if (config.hasValidSimPair()) {
            if (currentSubId == config.workSimSubId) {
                targetSubId = config.personalSimSubId
                targetContext = TargetContext.PERSONAL
                overrideMode = ManualOverrideMode.FORCE_PERSONAL
            } else {
                targetSubId = config.workSimSubId
                targetContext = TargetContext.WORK
                overrideMode = ManualOverrideMode.FORCE_WORK
            }
        } else {
            val next = sims.firstOrNull { it.subscriptionId != currentSubId } ?: return
            targetSubId = next.subscriptionId
            targetContext = if (next.isEmbedded) TargetContext.PERSONAL else TargetContext.WORK
            overrideMode = if (next.isEmbedded) ManualOverrideMode.FORCE_PERSONAL else ManualOverrideMode.FORCE_WORK
        }

        // Apply a 2-hour manual override so automatic geofence respects the user's manual tap
        val twoHoursLater = System.currentTimeMillis() + 2 * 60 * 60 * 1000L
        app.repository.updateConfig {
            it.copy(
                manualOverrideMode = overrideMode,
                manualOverrideUntilMs = twoHoursLater
            )
        }

        qsTile?.apply {
            state = Tile.STATE_UNAVAILABLE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = "Cambiando…"
            }
            updateTile()
        }

        CoroutineScope(Dispatchers.IO).launch {
            app.switchCoordinator.requestSwitch(
                targetSubId = targetSubId,
                targetContext = targetContext,
                triggerSource = "Acceso rápido (Quick Tile)"
            )
            refreshTileVisuals()
        }
    }

    private fun refreshTileVisuals() {
        val tile = qsTile ?: return
        val app = SimShiftApp.instance
        val sims = app.simInspector.getActiveSims()
        val currentSubId = app.simInspector.getDefaultDataSubId()
        val current = sims.firstOrNull { it.subscriptionId == currentSubId }

        if (current != null) {
            tile.label = current.compactLabel
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "${current.typeLabel} • Datos"
            }
            tile.state = if (current.isEmbedded) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        } else {
            tile.label = "SimShift"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "Tocar para cambiar"
            }
            tile.state = Tile.STATE_INACTIVE
        }
        tile.updateTile()
    }

    companion object {
        fun requestTileRefresh(context: Context) {
            runCatching {
                requestListeningState(
                    context,
                    ComponentName(context, SimShiftTileService::class.java)
                )
            }
        }
    }
}
