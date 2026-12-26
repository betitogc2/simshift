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
 * 2. Accessibility Service fallback (Samsung One UI SIM Manager; queues if screen locked)
 * 3. Actionable Notification fallback (1-tap open SIM Manager or retry)
 */
class HybridSimSwitchCoordinator(
    private val context: Context,
    private val repository: SimShiftRepository,
    private val simInspector: SimInspector,
    private val onStateChanged: () -> Unit
) {

    data class SwitchOutcome(
        val success: Boolean,
        val pendingUnlock: Boolean = false,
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
        val pref = config.enginePreference

        // 1. Try Shizuku if enabled by preference
        val tryShizuku = pref == SwitchEnginePreference.HYBRID_AUTO ||
            pref == SwitchEnginePreference.SHIZUKU_ONLY

        var shizukuFailureNote: String? = null
        if (tryShizuku) {
            val shizukuStatus = ShizukuSimSwitcher.getStatus(context)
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
                    return@withContext SwitchOutcome(true, false, "Shizuku", res.detail)
                } else {
                    shizukuFailureNote = res.detail
                }
            } else {
                shizukuFailureNote = "Shizuku: ${shizukuStatus.label}"
                if (config.notifyIfShizukuStopped && shizukuStatus == ShizukuStatus.NOT_RUNNING) {
                    SimShiftNotifications.showShizukuStoppedAlert(context)
                }
            }
        }

        // 2. Fallback to Accessibility Service if enabled & allowed
        val tryAccessibility = pref == SwitchEnginePreference.HYBRID_AUTO ||
            pref == SwitchEnginePreference.ACCESSIBILITY_ONLY
        if (tryAccessibility) {
            val service = SimShiftAccessibilityService.instance
            if (service != null) {
                val task = SimShiftAccessibilityService.PendingSwitch(
                    targetSim = toSim,
                    targetContext = targetContext,
                    triggerSource = triggerSource,
                    fromSimLabel = fromLabel
                )
                val startedImmediately = service.enqueueOrRun(task)
                if (startedImmediately) {
                    return@withContext SwitchOutcome(
                        success = true,
                        pendingUnlock = false,
                        engineUsed = "Accesibilidad (en progreso)",
                        detail = "Ejecutando cambio en Administrador de SIM de Samsung."
                    )
                } else {
                    SimShiftNotifications.showPendingUnlockNotification(context, toSim, targetContext)
                    val detail = "Pantalla bloqueada: cambio a ${toSim.shortTitle} en cola al desbloquear."
                    recordLogOnly(
                        fromLabel = fromLabel,
                        toSim = toSim,
                        targetContext = targetContext,
                        triggerSource = triggerSource,
                        engineUsed = "Accesibilidad (en cola)",
                        success = true,
                        detail = detail
                    )
                    return@withContext SwitchOutcome(
                        success = false,
                        pendingUnlock = true,
                        engineUsed = "Accesibilidad (en cola)",
                        detail = detail
                    )
                }
            }
        }

        // 3. Final fallback: Actionable Notification with 1-tap SIM Manager shortcut
        val reason = shizukuFailureNote
            ?: "Activa Shizuku o el respaldo de Accesibilidad para cambiar automáticamente."
        SimShiftNotifications.showManualActionNotification(context, toSim, targetContext, reason)
        recordLogOnly(
            fromLabel = fromLabel,
            toSim = toSim,
            targetContext = targetContext,
            triggerSource = triggerSource,
            engineUsed = "Notificación rápida",
            success = false,
            detail = "$reason Se envió notificación con acceso directo al Administrador de SIM."
        )
        onStateChanged()
        SwitchOutcome(
            success = false,
            pendingUnlock = false,
            engineUsed = "Notificación rápida",
            detail = reason
        )
    }

    fun onAccessibilityCompleted(
        task: SimShiftAccessibilityService.PendingSwitch,
        success: Boolean,
        detail: String
    ) {
        recordAndNotify(
            fromLabel = task.fromSimLabel,
            toSim = task.targetSim,
            targetContext = task.targetContext,
            triggerSource = task.triggerSource,
            engineUsed = "Accesibilidad",
            success = success,
            detail = detail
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
