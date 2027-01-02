package com.simshift.autosim.location

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.simshift.autosim.SimShiftApp
import com.simshift.autosim.domain.ManualOverrideMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (action) {
                    ACTION_EVALUATE_NOW -> {
                        SimShiftApp.instance.evaluateAndSwitchIfNeeded(
                            triggerSource = "Verificación desde notificación",
                            fetchFreshGps = true,
                            bypassDebounce = true
                        )
                    }
                    ACTION_RETRY_SWITCH -> {
                        val subId = intent.getIntExtra(EXTRA_TARGET_SUB_ID, -1)
                        val ctxLabel = intent.getStringExtra(EXTRA_CONTEXT_LABEL).orEmpty().ifBlank { "Reintento" }
                        if (subId > 0) {
                            SimShiftApp.instance.switchCoordinator.requestSwitch(
                                targetSubId = subId,
                                contextLabel = ctxLabel,
                                triggerSource = "Reintento manual desde notificación"
                            )
                        }
                    }
                    ACTION_RESUME_AUTO -> {
                        SimShiftApp.instance.repository.updateConfig {
                            it.copy(
                                manualOverrideMode = ManualOverrideMode.NONE,
                                manualOverrideSubId = -1,
                                manualOverrideUntilMs = 0L
                            )
                        }
                        SimShiftApp.instance.evaluateAndSwitchIfNeeded(
                            triggerSource = "Automático reanudado",
                            fetchFreshGps = true,
                            bypassDebounce = true
                        )
                    }
                    ACTION_DISABLE_MASTER -> {
                        SimShiftApp.instance.setMasterEnabled(
                            enabled = false,
                            triggerSource = "Desactivado desde notificación"
                        )
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_EVALUATE_NOW = "com.simshift.autosim.ACTION_EVALUATE_NOW"
        const val ACTION_RETRY_SWITCH = "com.simshift.autosim.ACTION_RETRY_SWITCH"
        const val ACTION_RESUME_AUTO = "com.simshift.autosim.ACTION_RESUME_AUTO"
        const val ACTION_DISABLE_MASTER = "com.simshift.autosim.ACTION_DISABLE_MASTER"
        const val EXTRA_TARGET_SUB_ID = "extra_target_sub_id"
        const val EXTRA_CONTEXT_LABEL = "extra_context_label"
    }
}
