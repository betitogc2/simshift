package com.simshift.autosim

import android.app.Application
import android.content.Context
import android.os.PowerManager
import com.simshift.autosim.data.SimShiftRepository
import com.simshift.autosim.domain.EngineHealthState
import com.simshift.autosim.domain.LiveRuntimeState
import com.simshift.autosim.domain.LocationSnapshot
import com.simshift.autosim.domain.ManualOverrideMode
import com.simshift.autosim.domain.ShizukuStatus
import com.simshift.autosim.domain.TargetContext
import com.simshift.autosim.domain.TransitionDebouncer
import com.simshift.autosim.domain.ZoneDecisionEngine
import com.simshift.autosim.location.GeofenceManager
import com.simshift.autosim.location.SimShiftMonitorService
import com.simshift.autosim.location.SimShiftNotifications
import com.simshift.autosim.location.WifiInspector
import com.simshift.autosim.switcher.HybridSimSwitchCoordinator
import com.simshift.autosim.switcher.ShizukuSimSwitcher
import com.simshift.autosim.switcher.SimInspector
import com.simshift.autosim.switcher.SimShiftAccessibilityService
import com.simshift.autosim.tile.SimShiftTileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import rikka.shizuku.Shizuku

class RuntimeStateHolder {
    private val _state = MutableStateFlow(LiveRuntimeState())
    val state: StateFlow<LiveRuntimeState> = _state.asStateFlow()

    fun update(transform: (LiveRuntimeState) -> LiveRuntimeState) {
        _state.update(transform)
    }

    fun updatePendingAccessibilityLabel(label: String?) {
        _state.update { it.copy(pendingAccessibilityTargetLabel = label) }
    }
}

class SimShiftApp : Application() {

    lateinit var repository: SimShiftRepository
        private set
    lateinit var simInspector: SimInspector
        private set
    lateinit var wifiInspector: WifiInspector
        private set
    lateinit var geofenceManager: GeofenceManager
        private set
    lateinit var switchCoordinator: HybridSimSwitchCoordinator
        private set
    val runtimeState = RuntimeStateHolder()

    private val debouncer = TransitionDebouncer()
    private val evalMutex = Mutex()
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshHealthAndSims()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        refreshHealthAndSims()
        if (repository.config.value.masterEnabled && repository.config.value.notifyIfShizukuStopped) {
            SimShiftNotifications.showShizukuStoppedAlert(this)
        }
    }

    private val shizukuPermissionListener = Shizuku.OnRequestPermissionResultListener { _, _ ->
        refreshHealthAndSims()
    }

    override fun onCreate() {
        super.onCreate()
        instance = this

        SimShiftNotifications.ensureChannels(this)
        repository = SimShiftRepository(this)
        simInspector = SimInspector(this)
        wifiInspector = WifiInspector(this)
        geofenceManager = GeofenceManager(this)
        switchCoordinator = HybridSimSwitchCoordinator(
            context = this,
            repository = repository,
            simInspector = simInspector,
            onStateChanged = { refreshHealthAndSims() }
        )

        runCatching {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
        }

        refreshHealthAndSims()
        syncAutomationServices()
    }

    fun refreshHealthAndSims() {
        val sims = simInspector.getActiveSims()
        val defaultSub = simInspector.getDefaultDataSubId()
        if (sims.isNotEmpty()) {
            repository.ensureDefaultSimAssignments(sims)
        }
        val wifi = wifiInspector.captureSnapshot()
        val health = inspectHealth()

        runtimeState.update {
            it.copy(
                activeSims = sims,
                currentDefaultDataSubId = defaultSub,
                lastWifi = wifi,
                health = health
            )
        }
        SimShiftTileService.requestTileRefresh(this)
    }

    fun inspectHealth(): EngineHealthState {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val ignoringBattery = pm?.isIgnoringBatteryOptimizations(packageName) == true
        return EngineHealthState(
            shizukuStatus = ShizukuSimSwitcher.getStatus(this),
            shizukuUid = ShizukuSimSwitcher.getUidOrMinusOne(),
            accessibilityEnabled = SimShiftAccessibilityService.isServiceEnabled(this),
            hasPhonePermission = simInspector.hasPhoneStatePermission(),
            hasFineLocation = geofenceManager.hasFineLocation(),
            hasBackgroundLocation = geofenceManager.hasBackgroundLocation(),
            hasNotificationsPermission = SimShiftNotifications.canPostNotifications(this),
            ignoringBatteryOptimizations = ignoringBattery,
            monitorServiceRunning = SimShiftMonitorService.isRunning
        )
    }

    fun syncAutomationServices() {
        val config = repository.config.value
        if (config.masterEnabled && (config.workZone.hasCoordinates || config.workZone.wifiTriggerEnabled || config.schedule.enabled)) {
            geofenceManager.syncGeofence(config)
            if (geofenceManager.hasFineLocation()) {
                SimShiftMonitorService.start(this)
            }
        } else {
            geofenceManager.removeGeofence()
            if (!config.masterEnabled) {
                SimShiftMonitorService.stop(this)
            }
        }
    }

    suspend fun evaluateAndSwitchIfNeeded(
        triggerSource: String,
        overrideLocation: LocationSnapshot? = null,
        fetchFreshGps: Boolean = false,
        geofenceHintInside: Boolean? = null,
        bypassDebounce: Boolean = false
    ): HybridSimSwitchCoordinator.SwitchOutcome? = evalMutex.withLock {
        val nowMs = System.currentTimeMillis()
        // Auto-expire temporary manual override if its deadline passed
        val currentCfg = repository.config.value
        val config = if (currentCfg.manualOverrideMode != ManualOverrideMode.NONE &&
            currentCfg.manualOverrideUntilMs > 0L &&
            nowMs >= currentCfg.manualOverrideUntilMs
        ) {
            repository.updateConfig {
                it.copy(manualOverrideMode = ManualOverrideMode.NONE, manualOverrideUntilMs = 0L)
            }
        } else {
            currentCfg
        }

        val sims = simInspector.getActiveSims()
        if (sims.isNotEmpty()) {
            repository.ensureDefaultSimAssignments(sims)
        }
        val latestConfig = repository.config.value
        val currentSubId = simInspector.getDefaultDataSubId()

        val location = overrideLocation
            ?: (if (fetchFreshGps) geofenceManager.fetchFreshLocation(highAccuracy = false) else null)
            ?: runtimeState.state.value.lastLocation
        val wifi = wifiInspector.captureSnapshot()

        val evaluation = ZoneDecisionEngine.evaluate(
            config = latestConfig,
            location = location,
            wifi = wifi,
            currentDataSubId = currentSubId,
            nowMs = nowMs,
            geofenceHintInside = geofenceHintInside
        )

        val debounce = debouncer.check(
            evaluation = evaluation,
            config = latestConfig,
            nowMs = nowMs,
            bypassDebounce = bypassDebounce
        )

        runtimeState.update {
            it.copy(
                activeSims = sims,
                currentDefaultDataSubId = currentSubId,
                lastLocation = location,
                lastWifi = wifi,
                lastEvaluation = evaluation,
                pendingTransitionContext = debounce.pendingContext,
                pendingTransitionSinceMs = debounce.pendingSinceMs,
                health = inspectHealth()
            )
        }

        if (!debounce.readyToSwitch) {
            return@withLock null
        }

        return@withLock switchCoordinator.requestSwitch(
            targetSubId = evaluation.targetSubId,
            targetContext = evaluation.desiredContext,
            triggerSource = "$triggerSource • ${evaluation.reason}"
        )
    }

    fun manualSwitchTo(
        targetContext: TargetContext,
        pauseHours: Int? = null,
        onComplete: ((HybridSimSwitchCoordinator.SwitchOutcome) -> Unit)? = null
    ) {
        appScope.launch {
            val config = repository.config.value
            val targetSub = if (targetContext == TargetContext.WORK) {
                config.workSimSubId
            } else {
                config.personalSimSubId
            }
            if (pauseHours != null) {
                val untilMs = if (pauseHours <= 0) 0L else System.currentTimeMillis() + pauseHours * 3_600_000L
                val mode = if (targetContext == TargetContext.WORK) {
                    ManualOverrideMode.FORCE_WORK
                } else {
                    ManualOverrideMode.FORCE_PERSONAL
                }
                repository.updateConfig {
                    it.copy(manualOverrideMode = mode, manualOverrideUntilMs = untilMs)
                }
            }
            val outcome = switchCoordinator.requestSwitch(
                targetSubId = targetSub,
                targetContext = targetContext,
                triggerSource = if (pauseHours != null) "Cambio manual (pausa ${pauseHours}h)" else "Cambio manual desde app"
            )
            refreshHealthAndSims()
            onComplete?.invoke(outcome)
        }
    }

    fun clearManualOverrideAndReevaluate() {
        debouncer.reset()
        repository.updateConfig {
            it.copy(manualOverrideMode = ManualOverrideMode.NONE, manualOverrideUntilMs = 0L)
        }
        appScope.launch {
            evaluateAndSwitchIfNeeded(
                triggerSource = "Modo automático reanudado",
                fetchFreshGps = true,
                bypassDebounce = true
            )
        }
    }

    companion object {
        lateinit var instance: SimShiftApp
            private set
    }
}
