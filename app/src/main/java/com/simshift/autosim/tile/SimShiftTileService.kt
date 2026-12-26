package com.simshift.autosim.tile

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.simshift.autosim.SimShiftApp
import com.simshift.autosim.domain.ManualOverrideMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SimShiftTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTileVisuals()
    }

    override fun onClick() {
        super.onClick()
        val app = SimShiftApp.instance
        val sims = app.simInspector.getActiveSims()
        if (sims.size < 2) return
        val currentSubId = app.simInspector.getDefaultDataSubId()
        val currentIdx = sims.indexOfFirst { it.subscriptionId == currentSubId }
        val next = sims[(currentIdx + 1).mod(sims.size)]

        val twoHoursLater = System.currentTimeMillis() + 2 * 60 * 60 * 1000L
        app.repository.updateConfig {
            it.copy(
                manualOverrideMode = ManualOverrideMode.FORCE_SIM,
                manualOverrideSubId = next.subscriptionId,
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
                targetSubId = next.subscriptionId,
                contextLabel = "Manual (${next.compactLabel})",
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
