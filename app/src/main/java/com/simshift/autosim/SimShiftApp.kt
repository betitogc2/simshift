package com.simshift.autosim

import android.app.Application
import android.content.Context
import android.os.PowerManager
import com.simshift.autosim.appmonitor.AppMonitorService
import com.simshift.autosim.appmonitor.ForegroundAppInspector
import com.simshift.autosim.data.SimShiftRepository
import com.simshift.autosim.domain.ActiveAppSnapshot
import com.simshift.autosim.domain.EngineHealthState
import com.simshift.autosim.domain.LiveRuntimeState
import com.simshift.autosim.domain.LocationSnapshot
import com.simshift.autosim.domain.ManualOverrideMode
import com.simshift.autosim.domain.TransitionDebouncer
import com.simshift.autosim.domain.ZoneDecisionEngine
import com.simshift.autosim.location.BackgroundScheduler
import com.simshift.autosim.location.GeofenceManager
import com.simshift.autosim.location.SimShiftNotifications
import com.simshift.autosim.location.WifiInspector
import com.simshift.autosim.switcher.HybridSimSwitchCoordinator
import com.simshift.autosim.switcher.ShizukuSimSwitcher
import com.simshift.autosim.switcher.SimInspector
import com.simshift.autosim.tile.SimShiftTileService
import com.simshift.autosim.tile.SimShiftToggleTileService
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
    }

    private val shizukuPermissionListener = Shizuku.OnRequestPermissionResultListener { _, _ ->
        refreshHealthAndSims()
    }

    override fun onCreate() {
        super.onCreate()
        instance = this

        // Removes any leftover persistent monitor notification from older versions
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
        SimShiftToggleTileService.requestTileRefresh(this)
    }

    fun inspectHealth(): EngineHealthState {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val ignoringBattery = pm?.isIgnoringBatteryOptimizations(packageName) == true
        val usbDebug = runCatching {
            android.provider.Settings.Global.getInt(
                contentResolver,
                android.provider.Settings.Global.ADB_ENABLED,
                0
            ) == 1
        }.getOrDefault(false)
        val adbTimeoutOff = runCatching {
            android.provider.Settings.Global.getLong(
                contentResolver,
                "adb_allowed_connection_time",
                604_800_000L
            ) == 0L
        }.getOrDefault(false)

        val config = repository.config.value
        val silentBgActive = config.masterEnabled && config.hasAnyConfiguredTrigger()
        val hasUsageStats = ForegroundAppInspector.hasUsageStatsPermission(this)

        return EngineHealthState(
            shizukuStatus = ShizukuSimSwitcher.getStatus(this),
            shizukuUid = ShizukuSimSwitcher.getUidOrMinusOne(),
            shizukuVersionName = ShizukuSimSwitcher.getInstalledVersionName(this),
            usbDebuggingEnabled = usbDebug,
            adbTimeoutDisabled = adbTimeoutOff,
            hasPhonePermission = simInspector.hasPhoneStatePermission(),
            hasFineLocation = geofenceManager.hasFineLocation(),
            hasBackgroundLocation = geofenceManager.hasBackgroundLocation(),
            hasNotificationsPermission = SimShiftNotifications.canPostNotifications(this),
            hasUsageStatsPermission = hasUsageStats,
            ignoringBatteryOptimizations = ignoringBattery,
            monitorServiceRunning = silentBgActive,
            appMonitorRunning = AppMonitorService.isRunning
        )
    }

    fun setMasterEnabled(enabled: Boolean, triggerSource: String = "Control principal") {
        debouncer.reset()
        repository.updateConfig { it.copy(masterEnabled = enabled) }
        if (!enabled) {
            runtimeState.update { it.copy(activeApp = ActiveAppSnapshot()) }
        }
        syncAutomationServices()
        refreshHealthAndSims()
    }

    fun updateActiveAppSnapshot(snapshot: ActiveAppSnapshot) {
        runtimeState.update { it.copy(activeApp = snapshot) }
    }

    fun syncAutomationServices() {
        val config = repository.config.value
        if (config.masterEnabled && config.hasAnyZoneTrigger()) {
            geofenceManager.syncGeofence(config)
            BackgroundScheduler.scheduleNext(this, config, fastDebouncePoll = false)
        } else {
            geofenceManager.removeGeofence()
            BackgroundScheduler.cancel(this)
        }

        val shouldRunAppMonitor = config.masterEnabled &&
            config.hasActiveAppRules() &&
            ForegroundAppInspector.hasUsageStatsPermission(this)
        if (shouldRunAppMonitor) {
            AppMonitorService.start(this)
        } else {
            AppMonitorService.stop(this)
        }
    }

    suspend fun evaluateAndSwitchIfNeeded(
        triggerSource: String,
        overrideLocation: LocationSnapshot? = null,
        fetchFreshGps: Boolean = false,
        geofenceHintZoneId: String? = null,
        geofenceHintInside: Boolean? = null,
        bypassDebounce: Boolean = false
    ): HybridSimSwitchCoordinator.SwitchOutcome? = evalMutex.withLock {
        val nowMs = System.currentTimeMillis()
        val currentCfg = repository.config.value
        if (currentCfg.manualOverrideMode != ManualOverrideMode.NONE &&
            currentCfg.manualOverrideUntilMs > 0L &&
            nowMs >= currentCfg.manualOverrideUntilMs
        ) {
            repository.updateConfig {
                it.copy(
                    manualOverrideMode = ManualOverrideMode.NONE,
                    manualOverrideSubId = -1,
                    manualOverrideUntilMs = 0L
                )
            }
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
        val currentApp = runtimeState.state.value.activeApp.let { existing ->
            existing.copy(isVoipCallActive = ForegroundAppInspector.isVoipOrVoiceCallActive(this))
        }

        val evaluation = ZoneDecisionEngine.evaluate(
            config = latestConfig,
            location = location,
            wifi = wifi,
            currentDataSubId = currentSubId,
            nowMs = nowMs,
            geofenceHintZoneId = geofenceHintZoneId,
            geofenceHintInside = geofenceHintInside,
            activeApp = currentApp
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
                activeApp = currentApp,
                lastEvaluation = evaluation,
                pendingTargetSubId = debounce.pendingTargetSubId,
                pendingContextLabel = debounce.pendingContextLabel,
                pendingTransitionSinceMs = debounce.pendingSinceMs,
                health = inspectHealth()
            )
        }
        SimShiftToggleTileService.requestTileRefresh(this)

        // If a debounce timer just started, arm a faster silent alarm to confirm exit/enter cleanly
        if (debounce.pendingTargetSubId > 0) {
            BackgroundScheduler.scheduleNext(this, latestConfig, fastDebouncePoll = true)
        }

        if (!debounce.readyToSwitch) {
            return@withLock null
        }

        return@withLock switchCoordinator.requestSwitch(
            targetSubId = evaluation.targetSubId,
            contextLabel = evaluation.contextLabel,
            triggerSource = evaluation.reason
        )
    }

    fun manualSwitchToSubId(
        targetSubId: Int,
        simLabel: String,
        pauseHours: Int? = 2,
        onComplete: ((HybridSimSwitchCoordinator.SwitchOutcome) -> Unit)? = null
    ) {
        appScope.launch {
            if (pauseHours != null) {
                val untilMs = if (pauseHours <= 0) 0L else System.currentTimeMillis() + pauseHours * 3_600_000L
                repository.updateConfig {
                    it.copy(
                        manualOverrideMode = ManualOverrideMode.FORCE_SIM,
                        manualOverrideSubId = targetSubId,
                        manualOverrideUntilMs = untilMs
                    )
                }
            }
            val outcome = switchCoordinator.requestSwitch(
                targetSubId = targetSubId,
                contextLabel = "Manual ($simLabel)",
                triggerSource = if (pauseHours != null) "Cambio manual (pausa ${pauseHours}h)" else "Cambio manual desde app"
            )
            refreshHealthAndSims()
            onComplete?.invoke(outcome)
        }
    }

    fun clearManualOverrideAndReevaluate() {
        debouncer.reset()
        repository.updateConfig {
            it.copy(
                manualOverrideMode = ManualOverrideMode.NONE,
                manualOverrideSubId = -1,
                manualOverrideUntilMs = 0L
            )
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
