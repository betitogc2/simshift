package com.simshift.autosim.switcher

import android.content.Context
import com.simshift.autosim.data.SimShiftRepository
import com.simshift.autosim.domain.ShizukuStatus
import com.simshift.autosim.domain.SimSlotInfo
import com.simshift.autosim.domain.SwitchEnginePreference
import com.simshift.autosim.domain.SwitchLogEntry
import com.simshift.autosim.domain.TargetContext
import com.simshift.autosim.location.SimShiftNotifications
import com.simshift.autosim.tile.SimShiftTileService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Coordinates SIM data switching across:
 * 1. Shizuku (silent background, screen-off capable)
 * 2. Actionable Notification fallback (1-tap open Samsung SIM Manager or retry)
 */
class HybridSimSwitchCoordinator(
    private val context: Context,
    private val repository: SimShiftRepository,
    private val simInspector: SimInspector,
    private val onStateChanged: () -> Unit
) {

    data class SwitchOutcome(
        val success: Boolean,
        val engineUsed: String,
        val detail: String
    )

    suspend fun requestSwitch(
        targetSubId: Int,
        targetContext: TargetContext,
        triggerSource: String
    ): SwitchOutcome = withContext(Dispatchers.IO) {
        val sims = simInspector.getActiveSims()
        val currentSubId = simInspector.getDefaultDataSubId()
        val fromSim = sims.firstOrNull { it.subscriptionId == currentSubId }
        val toSim = sims.firstOrNull { it.subscriptionId == targetSubId }
            ?: return@withContext SwitchOutcome(
                success = false,
                engineUsed = "Ninguno",
                detail = "No se encontró la SIM destino (subId=$targetSubId) entre las líneas activas."
            )

        val fromLabel = fromSim?.shortTitle ?: "SIM actual"
        if (currentSubId == targetSubId) {
            return@withContext SwitchOutcome(
                success = true,
                engineUsed = "Sin cambios",
                detail = "${toSim.shortTitle} ya está activa para datos móviles."
            )
        }

        val config = repository.config.value

        // 1. Primary engine: Shizuku silent background Binder IPC
        val shizukuStatus = ShizukuSimSwitcher.getStatus(context)
        val failureReason: String
        if (shizukuStatus == ShizukuStatus.READY) {
            val res = ShizukuSimSwitcher.switchDefaultDataSim(context, targetSubId)
            if (res.success) {
                recordAndNotify(
                    fromLabel = fromLabel,
                    toSim = toSim,
                    targetContext = targetContext,
                    triggerSource = triggerSource,
                    engineUsed = "Shizuku",
                    success = true,
                    detail = res.detail
                )
                return@withContext SwitchOutcome(true, "Shizuku", res.detail)
            } else {
                failureReason = res.detail
            }
        } else {
            failureReason = "Shizuku: ${shizukuStatus.label}"
            if (config.notifyIfShizukuStopped && shizukuStatus == ShizukuStatus.NOT_RUNNING) {
                SimShiftNotifications.showShizukuStoppedAlert(context)
            }
        }

        // 2. Fallback: Actionable Notification with 1-tap Samsung SIM Manager shortcut
        if (config.enginePreference == SwitchEnginePreference.HYBRID_AUTO) {
            SimShiftNotifications.showManualActionNotification(context, toSim, targetContext, failureReason)
        }
        recordLogOnly(
            fromLabel = fromLabel,
            toSim = toSim,
            targetContext = targetContext,
            triggerSource = triggerSource,
            engineUsed = "Notificación rápida",
            success = false,
            detail = "$failureReason • Se envió aviso con acceso directo al Administrador de SIM."
        )
        onStateChanged()
        SwitchOutcome(
            success = false,
            engineUsed = "Notificación rápida",
            detail = failureReason
        )
    }

    private fun recordAndNotify(
        fromLabel: String,
        toSim: SimSlotInfo,
        targetContext: TargetContext,
        triggerSource: String,
        engineUsed: String,
        success: Boolean,
        detail: String
    ) {
        recordLogOnly(fromLabel, toSim, targetContext, triggerSource, engineUsed, success, detail)
        if (success && repository.config.value.notifyOnSwitch) {
            SimShiftNotifications.showSwitchSuccessNotification(
                context = context,
                toSim = toSim,
                targetContext = targetContext,
                triggerSource = triggerSource,
                engineUsed = engineUsed
            )
        } else if (!success) {
            SimShiftNotifications.showManualActionNotification(context, toSim, targetContext, detail)
        }
        SimShiftTileService.requestTileRefresh(context)
        onStateChanged()
    }

    private fun recordLogOnly(
        fromLabel: String,
        toSim: SimSlotInfo,
        targetContext: TargetContext,
        triggerSource: String,
        engineUsed: String,
        success: Boolean,
        detail: String
    ) {
        repository.appendHistory(
            SwitchLogEntry(
                id = System.currentTimeMillis(),
                timestampMs = System.currentTimeMillis(),
                fromSimLabel = fromLabel,
                toSimLabel = toSim.shortTitle,
                toSubId = toSim.subscriptionId,
                targetContext = targetContext,
                triggerSource = triggerSource,
                engineUsed = engineUsed,
                success = success,
                detail = detail
            )
        )
    }
}
