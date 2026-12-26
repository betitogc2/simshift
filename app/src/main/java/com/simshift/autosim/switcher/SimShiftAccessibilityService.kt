package com.simshift.autosim.switcher

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.simshift.autosim.SimShiftApp
import com.simshift.autosim.domain.SimSlotInfo
import com.simshift.autosim.domain.TargetContext

/**
 * Fallback Accessibility automation engine for Samsung One UI SIM Manager.
 *
 * Only runs when triggered by [HybridSimSwitchCoordinator] (e.g., Shizuku is stopped after reboot
 * or user chose Accessibility-only mode). If the screen is locked, queues the request and executes
 * automatically as soon as the user unlocks the phone (ACTION_USER_PRESENT).
 */
class SimShiftAccessibilityService : AccessibilityService() {

    private enum class Step {
        IDLE,
        WAITING_SIM_MANAGER,
        WAITING_SIM_PICKER,
        WAITING_CONFIRMATION
    }

    data class PendingSwitch(
        val targetSim: SimSlotInfo,
        val targetContext: TargetContext,
        val triggerSource: String,
        val fromSimLabel: String,
        val requestedAtMs: Long = System.currentTimeMillis()
    )

    private val handler = Handler(Looper.getMainLooper())
    private var step: Step = Step.IDLE
    private var activeTask: PendingSwitch? = null
    private var lastActionTimeMs: Long = 0L

    private val timeoutRunnable = Runnable {
        val task = activeTask ?: return@Runnable
        finishTask(
            task = task,
            success = false,
            detail = "Tiempo agotado (12 s) esperando el menú Administrador de SIM de Samsung."
        )
    }

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_USER_PRESENT) {
                val queued = queuedWhileLocked
                if (queued != null && step == Step.IDLE) {
                    queuedWhileLocked = null
                    SimShiftApp.instance.runtimeState.updatePendingAccessibilityLabel(null)
                    handler.postDelayed({ beginSwitchNow(queued) }, 500L)
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        runCatching {
            registerReceiver(unlockReceiver, IntentFilter(Intent.ACTION_USER_PRESENT))
        }
        SimShiftApp.instance.refreshHealthAndSims()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun cleanup() {
        runCatching { unregisterReceiver(unlockReceiver) }
        handler.removeCallbacksAndMessages(null)
        activeTask = null
        step = Step.IDLE
        if (instance === this) {
            instance = null
        }
        runCatching { SimShiftApp.instance.refreshHealthAndSims() }
    }

    fun enqueueOrRun(task: PendingSwitch): Boolean {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val isLocked = km?.isKeyguardLocked == true
        if (isLocked) {
            queuedWhileLocked = task
            SimShiftApp.instance.runtimeState.updatePendingAccessibilityLabel(task.targetSim.shortTitle)
            return false // Queued until user unlocks screen
        }
        handler.post { beginSwitchNow(task) }
        return true
    }

    private fun beginSwitchNow(task: PendingSwitch) {
        // Check if already switched
        val current = SimShiftApp.instance.simInspector.getDefaultDataSubId()
        if (current == task.targetSim.subscriptionId) {
            finishTask(task, true, "La SIM destino ya estaba activa para datos móviles.")
            return
        }

        handler.removeCallbacks(timeoutRunnable)
        activeTask = task
        step = Step.WAITING_SIM_MANAGER
        lastActionTimeMs = 0L
        handler.postDelayed(timeoutRunnable, TASK_TIMEOUT_MS)

        val opened = SimSettingsOpener.openSimManager(this)
        if (!opened) {
            finishTask(task, false, "No se pudo abrir el Administrador de SIM en este dispositivo.")
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val task = activeTask ?: return
        if (step == Step.IDLE) return

        val now = System.currentTimeMillis()
        if (now - lastActionTimeMs < ACTION_COOLDOWN_MS) return

        // Quick verification: did the OS already switch to targetSubId?
        val currentDataSub = SimShiftApp.instance.simInspector.getDefaultDataSubId()
        if (currentDataSub == task.targetSim.subscriptionId) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            finishTask(task, true, "Cambio completado vía Accesibilidad en Administrador de SIM.")
            return
        }

        val root = rootInActiveWindow ?: return
        try {
            when (step) {
                Step.WAITING_SIM_MANAGER -> handleSimManagerScreen(root, task)
                Step.WAITING_SIM_PICKER -> handleSimPickerDialog(root, task)
                Step.WAITING_CONFIRMATION -> handleConfirmationDialog(root, task)
                Step.IDLE -> Unit
            }
        } finally {
            runCatching { root.recycle() }
        }
    }

    private fun handleSimManagerScreen(root: AccessibilityNodeInfo, task: PendingSwitch) {
        // Look for "Datos móviles" / "Mobile data" row in Samsung SIM Manager
        val mobileDataLabels = listOf(
            "datos móviles",
            "datos moviles",
            "mobile data",
            "cellular data",
            "tarjeta sim preferida"
        )
        val node = findNodeMatchingAny(root, mobileDataLabels)
        if (node != null && clickNodeOrParent(node)) {
            lastActionTimeMs = System.currentTimeMillis()
            step = Step.WAITING_SIM_PICKER
            return
        }

        // Some One UI versions show a direct SIM toggle dialog if opened straight to data picker
        handleSimPickerDialog(root, task)
    }

    private fun handleSimPickerDialog(root: AccessibilityNodeInfo, task: PendingSwitch) {
        val target = task.targetSim
        val candidateTerms = buildList {
            if (target.displayName.isNotBlank()) add(target.displayName.lowercase())
            if (target.carrierName.isNotBlank()) add(target.carrierName.lowercase())
            if (target.isEmbedded) {
                add("esim")
                add("esim 1")
            } else {
                add("sim ${target.slotIndex + 1}")
                add("sim${target.slotIndex + 1}")
            }
        }.distinct()

        val node = findNodeMatchingAny(root, candidateTerms)
        if (node != null && clickNodeOrParent(node)) {
            lastActionTimeMs = System.currentTimeMillis()
            step = Step.WAITING_CONFIRMATION
            // Check after 900ms if switch succeeded without extra confirmation dialog
            handler.postDelayed({
                val active = activeTask ?: return@postDelayed
                val current = SimShiftApp.instance.simInspector.getDefaultDataSubId()
                if (current == active.targetSim.subscriptionId) {
                    performGlobalAction(GLOBAL_ACTION_BACK)
                    finishTask(active, true, "Cambio verificado vía Accesibilidad (One UI).")
                }
            }, 950L)
        }
    }

    private fun handleConfirmationDialog(root: AccessibilityNodeInfo, task: PendingSwitch) {
        val confirmTerms = listOf("cambiar", "change", "aceptar", "ok", "sí", "si", "confirmar")
        val button = findClickableButtonMatchingAny(root, confirmTerms)
        if (button != null && clickNodeOrParent(button)) {
            lastActionTimeMs = System.currentTimeMillis()
            handler.postDelayed({
                val active = activeTask ?: return@postDelayed
                val current = SimShiftApp.instance.simInspector.getDefaultDataSubId()
                performGlobalAction(GLOBAL_ACTION_BACK)
                val ok = current == active.targetSim.subscriptionId
                finishTask(
                    active,
                    ok,
                    if (ok) "Cambio confirmado vía Accesibilidad (One UI)."
                    else "Se confirmó el diálogo, pero el sistema aún reporta subId=$current."
                )
            }, 1000L)
        }
    }

    private fun findNodeMatchingAny(root: AccessibilityNodeInfo, terms: List<String>): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            val text = buildString {
                current.text?.let { append(it).append(' ') }
                current.contentDescription?.let { append(it) }
            }.trim().lowercase()

            if (text.isNotEmpty() && terms.any { term -> text == term || text.contains(term) }) {
                return current
            }
            for (i in 0 until current.childCount) {
                current.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    private fun findClickableButtonMatchingAny(
        root: AccessibilityNodeInfo,
        terms: List<String>
    ): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            val text = buildString {
                current.text?.let { append(it).append(' ') }
                current.contentDescription?.let { append(it) }
            }.trim().lowercase()

            val isButton = current.className?.toString()?.contains("Button", ignoreCase = true) == true
            if (isButton && text.isNotEmpty() && terms.any { term -> text == term || text.startsWith(term) }) {
                return current
            }
            for (i in 0 until current.childCount) {
                current.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 6) {
            if (current.isClickable && current.isEnabled) {
                return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            current = current.parent
            depth++
        }
        return false
    }

    private fun finishTask(task: PendingSwitch, success: Boolean, detail: String) {
        handler.removeCallbacks(timeoutRunnable)
        activeTask = null
        step = Step.IDLE
        SimShiftApp.instance.switchCoordinator.onAccessibilityCompleted(task, success, detail)
    }

    override fun onInterrupt() {
        handler.removeCallbacks(timeoutRunnable)
        activeTask = null
        step = Step.IDLE
    }

    companion object {
        private const val TASK_TIMEOUT_MS = 12_000L
        private const val ACTION_COOLDOWN_MS = 380L

        @Volatile
        var instance: SimShiftAccessibilityService? = null
            private set

        @Volatile
        var queuedWhileLocked: PendingSwitch? = null
            private set

        fun isServiceEnabled(context: Context): Boolean {
            if (instance != null) return true
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            val expected = "${context.packageName}/${SimShiftAccessibilityService::class.java.name}"
            val shortExpected = "${context.packageName}/.switcher.SimShiftAccessibilityService"
            return enabledServices.contains(expected, ignoreCase = true) ||
                enabledServices.contains(shortExpected, ignoreCase = true)
        }
    }
}
