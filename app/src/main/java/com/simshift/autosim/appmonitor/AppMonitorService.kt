package com.simshift.autosim.appmonitor

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.simshift.autosim.SimShiftApp
import com.simshift.autosim.domain.ActiveAppSnapshot
import com.simshift.autosim.location.SimShiftNotifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Lightweight screen-aware foreground app monitor.
 *
 * - Runs ONLY when masterEnabled == true AND at least one AppRule is enabled AND Usage Access is granted.
 * - Polls every ~1.5s ONLY while the screen is ON (pauses immediately when screen turns OFF).
 * - Preserves active VoIP/Teams meetings via AudioManager.MODE_IN_COMMUNICATION detection and configurable exit grace.
 */
class AppMonitorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var pollJob: Job? = null
    private var screenOffRevertJob: Job? = null

    private var lastKnownForegroundPkg: String? = null
    private var activeRuleId: String? = null
    private var activeRulePackage: String? = null
    private var activeRuleLabel: String? = null
    private var activeRuleTargetSubId: Int = -1
    private var lastSeenMatchedMs: Long = 0L
    private var lastEvaluatedAppKey: String = ""

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    screenOffRevertJob?.cancel()
                    startPollingIfScreenOn()
                }
                Intent.ACTION_SCREEN_OFF -> {
                    pollJob?.cancel()
                    scheduleScreenOffGraceCheck()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = SimShiftApp.instance
        val config = app.repository.config.value

        if (!config.masterEnabled || !config.hasActiveAppRules() ||
            !ForegroundAppInspector.hasUsageStatsPermission(this)
        ) {
            stopSelf()
            return START_NOT_STICKY
        }

        val activeCount = config.appRules.count { it.enabled }
        val notif = SimShiftNotifications.buildAppMonitorNotification(
            context = this,
            activeRulesCount = activeCount,
            currentAppLabel = activeRuleLabel
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                SimShiftNotifications.NOTIF_ID_APP_MONITOR,
                notif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(SimShiftNotifications.NOTIF_ID_APP_MONITOR, notif)
        }

        startPollingIfScreenOn()
        return START_STICKY
    }

    private fun startPollingIfScreenOn() {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (pm?.isInteractive != true) return
        if (pollJob?.isActive == true) return

        pollJob = scope.launch {
            while (isActive) {
                runSingleAppCheck()
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    private fun scheduleScreenOffGraceCheck() {
        screenOffRevertJob?.cancel()
        if (activeRulePackage == null) return
        val app = SimShiftApp.instance
        val holdSec = app.repository.config.value.appExitHoldSeconds.coerceAtLeast(5)
        screenOffRevertJob = scope.launch {
            delay((holdSec + 2) * 1000L)
            runSingleAppCheck(screenOffCheck = true)
        }
    }

    private suspend fun runSingleAppCheck(screenOffCheck: Boolean = false) {
        val app = SimShiftApp.instance
        val config = app.repository.config.value
        if (!config.masterEnabled || !config.hasActiveAppRules()) {
            stopSelf()
            return
        }

        val nowMs = System.currentTimeMillis()
        val isVoip = ForegroundAppInspector.isVoipOrVoiceCallActive(this)
        val fgPkg = if (screenOffCheck) {
            null
        } else {
            val detected = ForegroundAppInspector.detectForegroundPackage(
                context = this,
                fallbackPackage = lastKnownForegroundPkg
            )
            lastKnownForegroundPkg = detected
            detected
        }

        val matchedNow = if (!fgPkg.isNullOrBlank()) {
            config.appRules.firstOrNull {
                it.enabled && it.targetSimSubId > 0 && it.packageName.equals(fgPkg, ignoreCase = true)
            }
        } else {
            null
        }

        if (matchedNow != null) {
            activeRuleId = matchedNow.id
            activeRulePackage = matchedNow.packageName
            activeRuleLabel = matchedNow.appLabel.ifBlank { matchedNow.packageName }
            activeRuleTargetSubId = matchedNow.targetSimSubId
            lastSeenMatchedMs = nowMs
        } else if (activeRulePackage != null) {
            val elapsedSec = ((nowMs - lastSeenMatchedMs) / 1000L).coerceAtLeast(0L)
            val graceExpired = elapsedSec >= config.appExitHoldSeconds.coerceAtLeast(0)
            val heldByCall = config.protectVoipCalls && isVoip
            if (graceExpired && !heldByCall) {
                // Grace period ended and no VoIP call -> clear active app rule so normal zone/default SIM resumes
                activeRuleId = null
                activeRulePackage = null
                activeRuleLabel = null
                activeRuleTargetSubId = -1
                lastSeenMatchedMs = 0L
            }
        }

        val snapshot = ActiveAppSnapshot(
            foregroundPackage = fgPkg,
            activeRuleId = activeRuleId,
            activeAppPackage = activeRulePackage,
            activeAppLabel = activeRuleLabel,
            activeTargetSubId = activeRuleTargetSubId,
            lastSeenMatchedMs = lastSeenMatchedMs,
            isInForegroundNow = matchedNow != null,
            isVoipCallActive = isVoip
        )
        app.updateActiveAppSnapshot(snapshot)

        val stateKey = "${activeRulePackage ?: "none"}|${activeRuleTargetSubId}|${isVoip}"
        if (stateKey != lastEvaluatedAppKey) {
            lastEvaluatedAppKey = stateKey
            val trigger = when {
                matchedNow != null -> "App abierta: ${matchedNow.appLabel}"
                activeRulePackage == null -> "Salida de app (regresando a regla de zona)"
                else -> "Estado de app actualizado"
            }
            app.evaluateAndSwitchIfNeeded(
                triggerSource = trigger,
                fetchFreshGps = false,
                bypassDebounce = true
            )
        }
    }

    override fun onDestroy() {
        isRunning = false
        runCatching { unregisterReceiver(screenReceiver) }
        pollJob?.cancel()
        screenOffRevertJob?.cancel()
        scope.cancel()
        runCatching { SimShiftApp.instance.updateActiveAppSnapshot(ActiveAppSnapshot()) }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val POLL_INTERVAL_MS = 1500L

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context) {
            val intent = Intent(context, AppMonitorService::class.java)
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, AppMonitorService::class.java))
            }
        }
    }
}
