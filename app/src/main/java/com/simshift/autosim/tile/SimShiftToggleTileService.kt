package com.simshift.autosim.tile

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.simshift.autosim.R
import com.simshift.autosim.SimShiftApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Quick Settings Tile to enable or disable SimShift automation in 1 tap directly from
 * Samsung's Quick Settings panel.
 */
class SimShiftToggleTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTileVisuals()
    }

    override fun onClick() {
        super.onClick()
        val app = SimShiftApp.instance
        val nextEnabled = !app.repository.config.value.masterEnabled
        app.setMasterEnabled(nextEnabled, triggerSource = "Panel rápido (Quick Tile)")
        refreshTileVisuals()

        if (nextEnabled) {
            CoroutineScope(Dispatchers.IO).launch {
                app.evaluateAndSwitchIfNeeded(
                    triggerSource = "Activado desde Panel rápido",
                    fetchFreshGps = true,
                    bypassDebounce = true
                )
                refreshTileVisuals()
            }
        }
    }

    private fun refreshTileVisuals() {
        val tile = qsTile ?: return
        val app = SimShiftApp.instance
        val config = app.repository.config.value
        val eval = app.runtimeState.state.value.lastEvaluation

        tile.label = getString(R.string.tile_toggle_label)
        if (config.masterEnabled) {
            tile.state = Tile.STATE_ACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = when {
                    eval?.isAppRuleMatch == true && !eval.matchedAppLabel.isNullOrBlank() ->
                        "Activo • ${eval.matchedAppLabel}"
                    !eval?.matchedZoneName.isNullOrBlank() ->
                        "Activo • ${eval.matchedZoneName}"
                    else -> "Activo"
                }
            }
        } else {
            tile.state = Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "Desactivado"
            }
        }
        tile.updateTile()
    }

    companion object {
        fun requestTileRefresh(context: Context) {
            runCatching {
                requestListeningState(
                    context,
                    ComponentName(context, SimShiftToggleTileService::class.java)
                )
            }
        }

        /**
         * Opens the system "Add Quick Settings Tile?" dialog on Android 13+ (One UI 5/6/7/8).
         */
        fun requestAddToQuickSettings(
            context: Context,
            onResult: (Int) -> Unit
        ): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
            val sbm = context.getSystemService(StatusBarManager::class.java) ?: return false
            return runCatching {
                sbm.requestAddTileService(
                    ComponentName(context, SimShiftToggleTileService::class.java),
                    context.getString(R.string.tile_toggle_label),
                    Icon.createWithResource(context, R.drawable.ic_simshift_notif),
                    context.mainExecutor
                ) { resultCode ->
                    onResult(resultCode)
                }
                true
            }.getOrDefault(false)
        }
    }
}
